package com.herovilleger.liveva;

import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.sound.sampled.*;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight, zero-lag, crash-safe multi-format audio player for LiveVA Custom Sound Alerts.
 * Supports .wav (Java Sound) and .ogg (LWJGL STBVorbis streaming) with unified volume control and zero nested JARs.
 * Starting a new sound automatically stops any currently playing sound so tracks never overlap.
 */
public final class CustomAudioPlayer {

    private static final AtomicLong PLAYBACK_GEN = new AtomicLong(0L);
    private static volatile Clip activeClip = null;
    private static volatile SourceDataLine activeLine = null;

    private CustomAudioPlayer() {}

    public static boolean isSupportedAudioFile(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".wav") || lower.endsWith(".ogg");
    }

    public static void stopCurrent() {
        PLAYBACK_GEN.incrementAndGet();
        Clip c = activeClip;
        activeClip = null;
        if (c != null) {
            try { c.stop(); } catch (Throwable ignored) {}
            try { c.close(); } catch (Throwable ignored) {}
        }
        SourceDataLine l = activeLine;
        activeLine = null;
        if (l != null) {
            try { l.stop(); } catch (Throwable ignored) {}
            try { l.flush(); } catch (Throwable ignored) {}
            try { l.close(); } catch (Throwable ignored) {}
        }
    }

    public static void play(File soundFile, float effectiveVolume) {
        if (soundFile == null || !soundFile.isFile()) return;
        float vol = Math.max(0.0f, Math.min(2.25f, effectiveVolume));
        if (vol <= 0.001f) return;

        stopCurrent();
        final long myGen = PLAYBACK_GEN.incrementAndGet();

        String lower = soundFile.getName().toLowerCase(Locale.ROOT);
        try {
            if (lower.endsWith(".ogg")) {
                playOgg(soundFile, vol, myGen);
            } else {
                playWav(soundFile, vol, myGen);
            }
        } catch (Throwable t) {
            if (PLAYBACK_GEN.get() == myGen) {
                LiveModClient.LOGGER.error("[LiveVA] Error playing sound: " + soundFile.getName(), t);
            }
        }
    }

    private static void playWav(File soundFile, float effectiveVolume, long myGen) throws Exception {
        AudioInputStream audioIn = AudioSystem.getAudioInputStream(soundFile);
        Clip clip = AudioSystem.getClip();
        clip.addLineListener(event -> {
            if (event.getType() == LineEvent.Type.STOP) {
                if (activeClip == clip) activeClip = null;
                try { clip.close(); } catch (Throwable ignored) {}
                try { audioIn.close(); } catch (Throwable ignored) {}
            }
        });
        clip.open(audioIn);
        if (PLAYBACK_GEN.get() != myGen) {
            try { clip.close(); } catch (Throwable ignored) {}
            try { audioIn.close(); } catch (Throwable ignored) {}
            return;
        }
        try {
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                float dB = (float) (20.0 * Math.log10(effectiveVolume));
                dB = Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), dB));
                gain.setValue(dB);
            }
        } catch (Throwable ignored) {}
        activeClip = clip;
        clip.start();
    }

    private static void playOgg(File soundFile, float effectiveVolume, long myGen) throws Exception {
        byte[] fileBytes = Files.readAllBytes(soundFile.toPath());
        if (fileBytes.length == 0 || PLAYBACK_GEN.get() != myGen) return;

        ByteBuffer nativeBuf = MemoryUtil.memAlloc(fileBytes.length);
        ShortBuffer pcmBuf = MemoryUtil.memAllocShort(4096);
        long decoder = 0L;
        SourceDataLine line = null;
        try {
            nativeBuf.put(fileBytes);
            nativeBuf.flip();

            int channels;
            int sampleRate;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer errBuf = stack.mallocInt(1);
                decoder = STBVorbis.stb_vorbis_open_memory(nativeBuf, errBuf, null);
                if (decoder == 0L || PLAYBACK_GEN.get() != myGen) {
                    return;
                }
                STBVorbisInfo info = STBVorbisInfo.malloc(stack);
                STBVorbis.stb_vorbis_get_info(decoder, info);
                channels = info.channels();
                sampleRate = info.sample_rate();
            }

            AudioFormat format = new AudioFormat(sampleRate, 16, channels, true, false);
            DataLine.Info lineInfo = new DataLine.Info(SourceDataLine.class, format);
            line = (SourceDataLine) AudioSystem.getLine(lineInfo);
            line.open(format);
            if (PLAYBACK_GEN.get() != myGen) return;
            activeLine = line;
            line.start();

            byte[] outBytes = new byte[4096 * 2];
            while (PLAYBACK_GEN.get() == myGen) {
                pcmBuf.clear();
                int samplesPerChannel = STBVorbis.stb_vorbis_get_samples_short_interleaved(decoder, channels, pcmBuf);
                if (samplesPerChannel <= 0) break;
                int totalSamples = samplesPerChannel * channels;
                for (int i = 0; i < totalSamples; i++) {
                    int scaled = Math.round(pcmBuf.get(i) * effectiveVolume);
                    if (scaled > 32767) scaled = 32767;
                    else if (scaled < -32768) scaled = -32768;
                    outBytes[i * 2] = (byte) (scaled & 0xFF);
                    outBytes[i * 2 + 1] = (byte) ((scaled >> 8) & 0xFF);
                }
                if (PLAYBACK_GEN.get() != myGen) break;
                line.write(outBytes, 0, totalSamples * 2);
            }
            if (PLAYBACK_GEN.get() == myGen) {
                line.drain();
            } else {
                line.flush();
            }
        } finally {
            if (line != null) {
                if (activeLine == line) activeLine = null;
                try { line.stop(); } catch (Throwable ignored) {}
                try { line.close(); } catch (Throwable ignored) {}
            }
            if (decoder != 0L) {
                STBVorbis.stb_vorbis_close(decoder);
            }
            MemoryUtil.memFree(pcmBuf);
            MemoryUtil.memFree(nativeBuf);
        }
    }
}
