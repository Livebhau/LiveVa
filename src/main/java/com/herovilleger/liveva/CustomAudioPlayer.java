package com.herovilleger.liveva;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import javax.sound.sampled.*;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.util.Locale;

/**
 * Lightweight, zero-lag, crash-safe multi-format audio player for LiveVA Custom Sound Alerts.
 * Supports .wav (Java Sound), .mp3 (JLayer pure-Java), and .ogg (LWJGL STBVorbis) with unified volume control.
 */
public final class CustomAudioPlayer {

    private CustomAudioPlayer() {}

    public static boolean isSupportedAudioFile(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".wav") || lower.endsWith(".mp3") || lower.endsWith(".ogg");
    }

    public static void play(File soundFile, float effectiveVolume) {
        if (soundFile == null || !soundFile.isFile()) return;
        float vol = Math.max(0.0f, Math.min(2.25f, effectiveVolume));
        if (vol <= 0.001f) return;

        String lower = soundFile.getName().toLowerCase(Locale.ROOT);
        try {
            if (lower.endsWith(".mp3")) {
                playMp3(soundFile, vol);
            } else if (lower.endsWith(".ogg")) {
                playOgg(soundFile, vol);
            } else {
                playWav(soundFile, vol);
            }
        } catch (Throwable t) {
            LiveModClient.LOGGER.error("[LiveVA] Error playing sound: " + soundFile.getName(), t);
        }
    }

    private static void playWav(File soundFile, float effectiveVolume) throws Exception {
        AudioInputStream audioIn = AudioSystem.getAudioInputStream(soundFile);
        Clip clip = AudioSystem.getClip();
        clip.addLineListener(event -> {
            if (event.getType() == LineEvent.Type.STOP) {
                try { clip.close(); } catch (Throwable ignored) {}
                try { audioIn.close(); } catch (Throwable ignored) {}
            }
        });
        clip.open(audioIn);
        try {
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                float dB = (float) (20.0 * Math.log10(effectiveVolume));
                dB = Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), dB));
                gain.setValue(dB);
            }
        } catch (Throwable ignored) {}
        clip.start();
    }

    private static void playMp3(File soundFile, float effectiveVolume) throws Exception {
        Bitstream bitstream = null;
        SourceDataLine line = null;
        try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(soundFile))) {
            bitstream = new Bitstream(bis);
            Decoder decoder = new Decoder();
            byte[] pcmBytes = new byte[4608];

            Header header;
            while ((header = bitstream.readFrame()) != null) {
                SampleBuffer output = (SampleBuffer) decoder.decodeFrame(header, bitstream);
                if (output != null) {
                    int len = output.getBufferLength();
                    if (len > 0) {
                        if (line == null) {
                            AudioFormat format = new AudioFormat(
                                    output.getSampleFrequency(),
                                    16,
                                    output.getChannelCount(),
                                    true,
                                    false
                            );
                            DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
                            line = (SourceDataLine) AudioSystem.getLine(info);
                            line.open(format);
                            line.start();
                        }
                        int byteCount = len * 2;
                        if (pcmBytes.length < byteCount) {
                            pcmBytes = new byte[byteCount];
                        }
                        short[] samples = output.getBuffer();
                        for (int i = 0; i < len; i++) {
                            int scaled = Math.round(samples[i] * effectiveVolume);
                            if (scaled > 32767) scaled = 32767;
                            else if (scaled < -32768) scaled = -32768;
                            pcmBytes[i * 2] = (byte) (scaled & 0xFF);
                            pcmBytes[i * 2 + 1] = (byte) ((scaled >> 8) & 0xFF);
                        }
                        line.write(pcmBytes, 0, byteCount);
                    }
                }
                bitstream.closeFrame();
            }
            if (line != null) {
                line.drain();
            }
        } finally {
            if (line != null) {
                try { line.stop(); } catch (Throwable ignored) {}
                try { line.close(); } catch (Throwable ignored) {}
            }
            if (bitstream != null) {
                try { bitstream.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void playOgg(File soundFile, float effectiveVolume) throws Exception {
        byte[] fileBytes = Files.readAllBytes(soundFile.toPath());
        if (fileBytes.length == 0) return;

        ByteBuffer nativeBuf = MemoryUtil.memAlloc(fileBytes.length);
        ShortBuffer pcm = null;
        SourceDataLine line = null;
        try {
            nativeBuf.put(fileBytes);
            nativeBuf.flip();

            int channels;
            int sampleRate;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer chBuf = stack.mallocInt(1);
                IntBuffer srBuf = stack.mallocInt(1);
                pcm = STBVorbis.stb_vorbis_decode_memory(nativeBuf, chBuf, srBuf);
                if (pcm == null) {
                    return;
                }
                channels = chBuf.get(0);
                sampleRate = srBuf.get(0);
            }

            AudioFormat format = new AudioFormat(sampleRate, 16, channels, true, false);
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
            line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(format);
            line.start();

            int totalSamples = pcm.remaining();
            int chunkSamples = 4096;
            byte[] outBytes = new byte[chunkSamples * 2];
            int idx = 0;
            while (idx < totalSamples) {
                int count = Math.min(chunkSamples, totalSamples - idx);
                for (int i = 0; i < count; i++) {
                    int scaled = Math.round(pcm.get(idx + i) * effectiveVolume);
                    if (scaled > 32767) scaled = 32767;
                    else if (scaled < -32768) scaled = -32768;
                    outBytes[i * 2] = (byte) (scaled & 0xFF);
                    outBytes[i * 2 + 1] = (byte) ((scaled >> 8) & 0xFF);
                }
                line.write(outBytes, 0, count * 2);
                idx += count;
            }
            line.drain();
        } finally {
            if (line != null) {
                try { line.stop(); } catch (Throwable ignored) {}
                try { line.close(); } catch (Throwable ignored) {}
            }
            if (pcm != null) {
                LibCStdlib.free(pcm);
            }
            MemoryUtil.memFree(nativeBuf);
        }
    }
}
