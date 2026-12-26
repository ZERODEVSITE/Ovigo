package com.ovigo.video;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Decodes the picked audio to PCM and computes the per-frame spectrum. */
final class Audio {
    private static final int N = 2048, MAX_SECONDS = 360;

    byte[] pcm;              // 16-bit little endian, interleaved
    int rate, channels, frames;
    float duration;
    float[][] bands;
    float[] bass;

    static Audio load(Context ctx, Uri uri) throws IOException {
        Audio a = new Audio();
        a.decode(ctx, uri);
        a.analyse();
        return a;
    }

    private void decode(Context ctx, Uri uri) throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(ctx, uri, null);
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount() && fmt == null; i++) {
                MediaFormat f = ex.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    fmt = f;
                    ex.selectTrack(i);
                }
            }
            if (fmt == null) throw new IOException("الملف مفيهوش صوت");
            rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int srcChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            while (true) {
                if (!inputDone) {
                    int in = dec.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        int size = ex.readSampleData(dec.getInputBuffer(in), 0);
                        if (size < 0) {
                            dec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            dec.queueInputBuffer(in, 0, size, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int o = dec.dequeueOutputBuffer(info, 10000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = dec.getOutputFormat();
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    srcChannels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (o >= 0) {
                    ByteBuffer buf = dec.getOutputBuffer(o);
                    buf.position(info.offset);
                    buf.limit(info.offset + info.size);
                    byte[] chunk = new byte[info.size];
                    buf.get(chunk);
                    channels = Math.min(2, srcChannels);
                    if (srcChannels <= 2) {
                        out.write(chunk, 0, chunk.length);
                    } else {
                        for (int p = 0; p + srcChannels * 2 <= chunk.length; p += srcChannels * 2)
                            out.write(chunk, p, 4);
                    }
                    dec.releaseOutputBuffer(o, false);
                    if (out.size() > (long) MAX_SECONDS * rate * channels * 2)
                        throw new IOException("الملف أطول من 6 دقايق");
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            pcm = out.toByteArray();
            if (pcm.length == 0) throw new IOException("معرفتش أقرا الصوت");
        } finally {
            if (dec != null) dec.release();
            ex.release();
        }
    }

    private void analyse() {
        ByteBuffer b = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN);
        int samples = pcm.length / (2 * channels);
        float[] mono = new float[samples];
        for (int i = 0; i < samples; i++) {
            float sum = 0;
            for (int ch = 0; ch < channels; ch++) sum += b.getShort((i * channels + ch) * 2) / 32768f;
            mono[i] = sum / channels;
        }
        duration = samples / (float) rate;
        frames = (int) Math.ceil(duration * Design.FPS);
        bands = new float[frames][48];
        bass = new float[frames];

        double[] re = new double[N], im = new double[N];
        for (int f = 0; f < frames; f++) {
            int start = (int) ((long) f * rate / Design.FPS) - N / 2;
            for (int i = 0; i < N; i++) {
                int s = start + i;
                double win = .5 - .5 * Math.cos(2 * Math.PI * i / (N - 1));
                re[i] = s >= 0 && s < samples ? mono[s] * win : 0;
                im[i] = 0;
            }
            fft(re, im);
            for (int k = 0; k < 48; k++) {
                double lo = 45 * Math.pow(12000 / 45.0, k / 48.0);
                double hi = Math.max(45 * Math.pow(12000 / 45.0, (k + 1) / 48.0), lo + 22);
                double sum = 0;
                int count = 0;
                for (int i = (int) Math.ceil(lo * N / rate); i <= N / 2 && i * (double) rate / N < hi; i++) {
                    sum += Math.hypot(re[i], im[i]);
                    count++;
                }
                bands[f][k] = (float) Math.log1p(count > 0 ? sum / count : 0);
            }
        }
        float[] col = new float[frames];
        for (int k = 0; k < 48; k++) {
            for (int f = 0; f < frames; f++) col[f] = bands[f][k];
            Arrays.sort(col);
            float low = col[(int) ((frames - 1) * .15f)], high = col[(int) ((frames - 1) * .98f)];
            float prev = 0;
            for (int f = 0; f < frames; f++) {
                float v = Math.max(0, Math.min(1, (bands[f][k] - low) / (high - low + 1e-6f)));
                if (f > 0) v = prev + (v - prev) * (v > prev ? .75f : .25f);
                bands[f][k] = prev = v;
            }
        }
        float prev = 0;
        for (int f = 0; f < frames; f++) {
            float v = 0;
            for (int k = 0; k < 10; k++) v += bands[f][k] / 10;
            if (f > 0) v = prev + (v - prev) * (v > prev ? .8f : .18f);
            bass[f] = prev = v;
        }
    }

    private static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len, wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int j = 0; j < len / 2; j++) {
                    int a = i + j, b = a + len / 2;
                    double tr = re[b] * cr - im[b] * ci, ti = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - tr; im[b] = im[a] - ti;
                    re[a] += tr; im[a] += ti;
                    double next = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr;
                    cr = next;
                }
            }
        }
    }
}
