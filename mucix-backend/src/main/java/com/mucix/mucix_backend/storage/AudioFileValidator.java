package com.mucix.mucix_backend.storage;

import com.mucix.mucix_backend.common.exception.InvalidFileException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Set;

/**
 * Validates uploaded audio by extension <em>and</em> by file signature (magic bytes),
 * so a renamed non-audio file is rejected before it reaches storage. Full decoding
 * is verified later by the Python service.
 */
@Component
public class AudioFileValidator {

    public static final Set<String> SONG_EXTENSIONS = Set.of("mp3", "wav", "flac", "ogg", "m4a", "aac");
    public static final Set<String> RECORDING_EXTENSIONS = Set.of("webm", "ogg", "wav", "m4a", "mp4", "mp3");

    private static final int HEADER_BYTES = 12;

    /**
     * @return the normalised (lower-case) file extension
     */
    public String validate(MultipartFile file, Set<String> allowedExtensions) {
        if (file == null || file.isEmpty()) {
            throw new InvalidFileException("Please select a non-empty audio file");
        }
        String extension = extensionOf(file.getOriginalFilename());
        if (!allowedExtensions.contains(extension)) {
            throw new InvalidFileException("Unsupported file type '." + extension + "'. Allowed: "
                    + String.join(", ", allowedExtensions.stream().sorted().toList()));
        }
        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()
                && !contentType.startsWith("audio/") && !contentType.startsWith("video/")
                && !contentType.equals("application/octet-stream")) {
            throw new InvalidFileException("File content type '" + contentType + "' is not audio");
        }
        byte[] header = readHeader(file);
        if (!matchesSignature(extension, header)) {
            throw new InvalidFileException("File content does not look like a valid ." + extension + " audio file");
        }
        return extension;
    }

    public static String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(HEADER_BYTES);
        } catch (IOException e) {
            throw new InvalidFileException("Could not read uploaded file", e);
        }
    }

    static boolean matchesSignature(String extension, byte[] h) {
        if (h.length < 4) {
            return false;
        }
        return switch (extension) {
            case "wav" -> h.length >= 12 && ascii(h, 0, "RIFF") && ascii(h, 8, "WAVE");
            case "flac" -> ascii(h, 0, "fLaC");
            case "ogg" -> ascii(h, 0, "OggS");
            case "mp3" -> ascii(h, 0, "ID3") || isMpegFrameSync(h);
            case "aac" -> ascii(h, 0, "ID3") || isAdts(h);
            case "m4a", "mp4" -> h.length >= 8 && ascii(h, 4, "ftyp");
            case "webm" -> (h[0] & 0xFF) == 0x1A && (h[1] & 0xFF) == 0x45 && (h[2] & 0xFF) == 0xDF && (h[3] & 0xFF) == 0xA3;
            default -> false;
        };
    }

    private static boolean ascii(byte[] h, int offset, String text) {
        if (h.length < offset + text.length()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (h[offset + i] != (byte) text.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isMpegFrameSync(byte[] h) {
        return (h[0] & 0xFF) == 0xFF && (h[1] & 0xE0) == 0xE0;
    }

    private static boolean isAdts(byte[] h) {
        return (h[0] & 0xFF) == 0xFF && (h[1] & 0xF6) == 0xF0;
    }
}
