package com.dsh.pet;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 宠物开口说话时播放的合成语音：短促音节，带停顿与句末语调，不依赖 TTS。 */
public final class VoiceFx {
    private static final Object LOCK = new Object();
    private static AudioTrack track;
    private static AudioManager audioManager;
    private static AudioFocusRequest focusRequest;
    private static Handler handler;
    private static EndTask endTask;
    private static int generation = 0;

    private static Handler mainHandler() {
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        return handler;
    }

    public static void speak(Context ctx, String text) {
        stop();
        if (ctx == null || text == null || text.length() == 0) return;
        if (!Config.voiceOn(ctx)) return;
        int vol = Config.voiceVolume(ctx);
        if (vol <= 0) return;
        int gen;
        synchronized (LOCK) { gen = ++generation; }
        Context app = ctx.getApplicationContext();
        new Thread(new PlayTask(app, text, vol, gen), "pet-voice").start();
    }

    public static void stop() {
        AudioTrack t;
        EndTask e;
        synchronized (LOCK) {
            generation++;
            t = track;
            track = null;
            e = endTask;
            endTask = null;
        }
        if (e != null && handler != null) handler.removeCallbacks(e);
        abandonFocus();
        if (t != null) {
            try { t.stop(); } catch (Throwable ignored) { }
            try { t.release(); } catch (Throwable ignored) { }
        }
    }

    public static void applyVolume(Context ctx) {
        if (ctx == null) return;
        float v = Config.voiceVolume(ctx) / 100f;
        synchronized (LOCK) {
            if (track != null) {
                try { track.setVolume(v); } catch (Throwable ignored) { }
            }
        }
    }

    private static boolean isPause(char c) {
        return c == '，' || c == ',' || c == '、' || c == '；' || c == ';'
                || c == '：' || c == ':' || c == '。' || c == '.' || c == '！' || c == '!'
                || c == '？' || c == '?' || c == '…' || c == '\n' || c == '—';
    }

    private static int pauseMs(char c) {
        if (c == '，' || c == ',' || c == '、' || c == '；' || c == ';' || c == '：' || c == ':') return 150;
        if (c == '。' || c == '.' || c == '！' || c == '!' || c == '？' || c == '?') return 280;
        if (c == '…') return 200;
        if (c == '\n') return 320;
        return 80;
    }

    private static final class Syl {
        float f0, f1;
        int gapMs;
    }

    private static final class FocusListener implements AudioManager.OnAudioFocusChangeListener {
        @Override
        public void onAudioFocusChange(int focusChange) { }
    }

    private static void abandonFocus() {
        AudioManager am;
        AudioFocusRequest req;
        synchronized (LOCK) {
            am = audioManager;
            req = focusRequest;
            focusRequest = null;
        }
        if (am != null && req != null) {
            try { am.abandonAudioFocusRequest(req); } catch (Throwable ignored) { }
        }
    }

    private static final class PlayTask implements Runnable {
        private final Context ctx;
        private final String text;
        private final int volume;
        private final int gen;

        PlayTask(Context c, String t, int v, int g) {
            ctx = c;
            text = t;
            volume = v;
            gen = g;
        }

        @Override
        public void run() {
            try {
                int rate = 22050;
                int syl = (int) (rate * 0.125f);
                List<Syl> list = new ArrayList<Syl>();
                Random rnd = new Random(text.hashCode());
                int count = 0;
                int phrasePos = 0;
                int phraseLen = 0;
                // 预扫描每句长度，用于自然降调
                int n = Math.min(text.length(), 120);
                for (int i = 0; i < n; i++) {
                    char c = text.charAt(i);
                    if (isPause(c)) {
                        if (!list.isEmpty()) {
                            Syl last = list.get(list.size() - 1);
                            last.gapMs = Math.max(last.gapMs, pauseMs(c));
                        }
                        phrasePos = 0;
                        phraseLen = 0;
                        continue;
                    }
                    if (Character.isWhitespace(c)) {
                        if (!list.isEmpty()) {
                            Syl last = list.get(list.size() - 1);
                            last.gapMs += 35;
                        }
                        continue;
                    }
                    if (count >= 28) break;
                    count++;
                    Syl s = new Syl();
                    float base = 165f + rnd.nextInt(75);
                    float decl = 1f - 0.08f * Math.min(1f, phrasePos / 6f);
                    s.f0 = base * decl;
                    s.f1 = s.f0 * (0.92f + rnd.nextFloat() * 0.2f);
                    if (c == '？' || c == '?') {
                        // 不会走到这里，问号由下面后处理
                    }
                    s.gapMs = 28 + rnd.nextInt(18);
                    list.add(s);
                    phrasePos++;
                    phraseLen++;
                    // 看下一个非空白字符是不是问号/叹号：给本句最后一个音节加语调
                    int j = i + 1;
                    while (j < n && Character.isWhitespace(text.charAt(j))) j++;
                    if (j < n) {
                        char nc = text.charAt(j);
                        if (nc == '？' || nc == '?') {
                            s.f1 = s.f0 * 1.28f;
                        } else if (nc == '！' || nc == '!') {
                            s.f0 *= 1.12f;
                            s.f1 = s.f0 * 0.9f;
                        }
                    }
                }
                if (list.isEmpty()) return;
                int total = 0;
                for (Syl s : list) {
                    total += syl + (s.gapMs * rate / 1000);
                }
                total = Math.min(total, rate * 10);
                short[] pcm = new short[total];
                int pos = 0;
                for (int si = 0; si < list.size() && pos < total; si++) {
                    Syl s = list.get(si);
                    int len = Math.min(syl, total - pos);
                    for (int i = 0; i < len; i++) {
                        float u = (float) i / Math.max(1, syl);
                        float env = (float) Math.sin(Math.PI * u);
                        if (u < 0.06f) env *= u / 0.06f;
                        if (u > 0.85f) env *= (1f - u) / 0.15f;
                        float freq = s.f0 + (s.f1 - s.f0) * u;
                        double phase = 2 * Math.PI * freq * i / rate;
                        double v = 0.78 * Math.sin(phase) + 0.48 * Math.sin(2 * phase)
                                + 0.32 * Math.sin(3 * phase) + 0.20 * Math.sin(4 * phase)
                                + 0.10 * Math.sin(5 * phase);
                        v += (rnd.nextFloat() - 0.5) * 0.045;
                        double out = v * env * 5600;
                        pcm[pos++] = (short) Math.max(-32000, Math.min(32000, out));
                    }
                    pos += Math.min(total - pos, s.gapMs * rate / 1000);
                }
                int fade = Math.min(300, pos);
                for (int i = 0; i < fade; i++) {
                    float g = (float) i / fade;
                    pcm[pos - 1 - i] = (short) (pcm[pos - 1 - i] * g);
                }
                synchronized (LOCK) {
                    if (gen != generation) return;
                }
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build();
                try {
                    AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) {
                        AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                                .setAudioAttributes(attrs)
                                .setOnAudioFocusChangeListener(new FocusListener())
                                .build();
                        am.requestAudioFocus(req);
                        synchronized (LOCK) {
                            audioManager = am;
                            focusRequest = req;
                        }
                    }
                } catch (Throwable t) {
                    Brain.diag("voice focus failed: " + t);
                }
                AudioFormat fmt = new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build();
                AudioTrack t = new AudioTrack.Builder()
                        .setAudioAttributes(attrs)
                        .setAudioFormat(fmt)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(pcm.length * 2)
                        .build();
                t.write(pcm, 0, pcm.length);
                t.setVolume(volume / 100f);
                EndTask task = new EndTask(gen);
                synchronized (LOCK) {
                    if (gen != generation) {
                        try { t.release(); } catch (Throwable ignored) { }
                        abandonFocus();
                        return;
                    }
                    track = t;
                    endTask = task;
                }
                try { t.play(); } catch (Throwable e) { Brain.diag("voice play failed: " + e); throw e; }
                mainHandler().postDelayed(task, pcm.length * 1000L / rate + 120L);
            } catch (Throwable t) {
                Brain.diag("voice failed: " + t);
                stop();
            }
        }
    }

    private static final class EndTask implements Runnable {
        private final int gen;

        EndTask(int g) { gen = g; }

        @Override
        public void run() {
            AudioTrack t = null;
            synchronized (LOCK) {
                if (gen != generation) return;
                t = track;
                track = null;
                endTask = null;
            }
            abandonFocus();
            if (t != null) {
                try { t.stop(); } catch (Throwable ignored) { }
                try { t.release(); } catch (Throwable ignored) { }
            }
        }
    }
}
