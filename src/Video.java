package com.ovigo.video;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.*;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Encodes the frames (H.264) and the audio (AAC) into one MP4. */
final class Video {
    interface Progress { void on(int percent, Bitmap preview); }

    private static final class Sample {
        byte[] data;
        long time;
        int flags;
    }

    private final List<Sample> audioSamples = new ArrayList<>();
    private MediaFormat audioFormat;

    static void export(Design design, Audio audio, File out, Progress progress) throws IOException {
        Video v = new Video();
        v.encodeAudio(audio);
        v.encodeVideo(design, audio, out, progress);
    }

    private void encodeAudio(Audio a) throws IOException {
        MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", a.rate, a.channels);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, a.channels == 2 ? 256000 : 128000);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        MediaCodec enc = MediaCodec.createEncoderByType("audio/mp4a-latm");
        try {
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int pos = 0, frame = 2 * a.channels;
            boolean inputDone = false;
            while (true) {
                if (!inputDone) {
                    int in = enc.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        ByteBuffer buf = enc.getInputBuffer(in);
                        buf.clear();
                        int size = Math.min(Math.min(buf.remaining(), 8192), a.pcm.length - pos);
                        size -= size % frame;
                        long time = (pos / frame) * 1000000L / a.rate;
                        if (size > 0) buf.put(a.pcm, pos, size);
                        pos += size;
                        inputDone = size == 0;
                        enc.queueInputBuffer(in, 0, size, time,
                                inputDone ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    }
                }
                int o = enc.dequeueOutputBuffer(info, 10000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    audioFormat = enc.getOutputFormat();
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer buf = enc.getOutputBuffer(o);
                        buf.position(info.offset);
                        Sample s = new Sample();
                        s.data = new byte[info.size];
                        buf.get(s.data);
                        s.time = info.presentationTimeUs;
                        s.flags = info.flags & ~MediaCodec.BUFFER_FLAG_END_OF_STREAM;
                        audioSamples.add(s);
                    }
                    enc.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
        } finally {
            enc.release();
        }
    }

    private void encodeVideo(Design design, Audio audio, File out, Progress progress) throws IOException {
        MediaCodec enc = MediaCodec.createEncoderByType("video/avc");
        MediaMuxer mux = null;
        try {
            int w = 1080, h = 1920;
            if (!enc.getCodecInfo().getCapabilitiesForType("video/avc").getVideoCapabilities()
                    .areSizeAndRateSupported(w, h, Design.FPS)) {
                w = 720;
                h = 1280;
            }
            MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            f.setInteger(MediaFormat.KEY_BIT_RATE, w == 1080 ? 9000000 : 5000000);
            f.setInteger(MediaFormat.KEY_FRAME_RATE, Design.FPS);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
            f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            Bitmap frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            canvas.scale(w / 1080f, h / 1920f);
            int[] px = new int[w * h];
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int next = 0, videoTrack = -1, audioTrack = -1, audioNext = 0;
            boolean inputDone = false;
            while (true) {
                if (!inputDone) {
                    int in = enc.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        long time = next * 1000000L / Design.FPS;
                        if (next < audio.frames) {
                            design.draw(canvas, next);
                            frame.getPixels(px, 0, w, 0, 0, w, h);
                            fill(enc.getInputImage(in), px, w, h);
                            enc.queueInputBuffer(in, 0, w * h * 3 / 2, time, 0);
                            if (next % 15 == 0)
                                progress.on(next * 100 / audio.frames,
                                        Bitmap.createScaledBitmap(frame, 270, 480, true));
                            next++;
                        } else {
                            enc.queueInputBuffer(in, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        }
                    }
                }
                int o = enc.dequeueOutputBuffer(info, 10000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    videoTrack = mux.addTrack(enc.getOutputFormat());
                    audioTrack = mux.addTrack(audioFormat);
                    mux.start();
                } else if (o >= 0) {
                    boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer buf = enc.getOutputBuffer(o);
                        buf.position(info.offset);
                        buf.limit(info.offset + info.size);
                        mux.writeSampleData(videoTrack, buf, info);
                        audioNext = writeAudio(mux, audioTrack, audioNext, info.presentationTimeUs);
                    }
                    enc.releaseOutputBuffer(o, false);
                    if (end) break;
                }
            }
            writeAudio(mux, audioTrack, audioNext, Long.MAX_VALUE);
            mux.stop();
        } finally {
            enc.release();
            if (mux != null) mux.release();
        }
    }

    private int writeAudio(MediaMuxer mux, int track, int from, long until) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (from < audioSamples.size() && audioSamples.get(from).time <= until) {
            Sample s = audioSamples.get(from++);
            info.set(0, s.data.length, s.time, s.flags);
            mux.writeSampleData(track, ByteBuffer.wrap(s.data), info);
        }
        return from;
    }

    /** ARGB to YUV420 (BT.709, limited range). */
    private static void fill(Image img, int[] px, int w, int h) {
        Image.Plane[] p = img.getPlanes();
        ByteBuffer yb = p[0].getBuffer(), ub = p[1].getBuffer(), vb = p[2].getBuffer();
        byte[] row = new byte[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = px[y * w + x], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                row[x] = (byte) (16 + ((47 * r + 157 * g + 16 * b + 128) >> 8));
            }
            yb.position(y * p[0].getRowStride());
            yb.put(row, 0, w);
        }
        for (int y = 0; y < h / 2; y++) {
            for (int x = 0; x < w / 2; x++) {
                int c = px[y * 2 * w + x * 2], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
                ub.put(y * p[1].getRowStride() + x * p[1].getPixelStride(),
                        (byte) (128 + ((-26 * r - 87 * g + 112 * b + 128) >> 8)));
                vb.put(y * p[2].getRowStride() + x * p[2].getPixelStride(),
                        (byte) (128 + ((112 * r - 102 * g - 10 * b + 128) >> 8)));
            }
        }
    }
}
