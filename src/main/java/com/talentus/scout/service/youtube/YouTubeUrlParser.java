package com.talentus.scout.service.youtube;

import com.talentus.scout.domain.enums.YouTubeSourceMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class YouTubeUrlParser {

    public static final Pattern VIDEO_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final Pattern PLAYLIST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{10,120}$");
    private static final Pattern CHANNEL_ID_PATTERN = Pattern.compile("^UC[A-Za-z0-9_-]{20,30}$");
    private static final Pattern HANDLE_PATTERN = Pattern.compile("^@[A-Za-z0-9._-]{2,80}$");
    private static final Pattern SLUG_IDENTIFIER_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{2,80}$");

    private static final Set<String> YOUTUBE_HOSTS = Set.of(
            "youtube.com",
            "www.youtube.com",
            "m.youtube.com",
            "music.youtube.com"
    );

    private static final Set<String> RESERVED_ROOT_SEGMENTS = Set.of(
            "watch", "playlist", "shorts", "live", "embed", "v", "feed", "results", "account", "Gaming"
    );

    private YouTubeUrlParser() {
    }

    public enum ChannelLookupType {
        CHANNEL_ID,
        HANDLE,
        USERNAME,
        CUSTOM
    }

    @Getter
    @Builder
    @AllArgsConstructor
    public static class ParsedYouTubeSource {
        private final YouTubeSourceMode mode;
        private final String videoId;
        private final String playlistId;
        private final ChannelLookupType channelLookupType;
        private final String channelIdentifier;

        public String getCanonicalKey() {
            return switch (mode) {
                case SINGLE_VIDEO -> "VIDEO:" + videoId;
                case PLAYLIST -> "PLAYLIST:" + playlistId;
                case CHANNEL -> "CHANNEL:" + channelLookupType + ":" + channelIdentifier.toLowerCase(Locale.ROOT);
            };
        }
    }

    public static boolean isValidVideoId(String candidate) {
        return candidate != null && VIDEO_ID_PATTERN.matcher(candidate).matches();
    }

    public static ParsedYouTubeSource parse(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("El atleta no tiene un enlace de YouTube configurado.");
        }

        String trimmed = rawUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("El enlace de YouTube registrado no tiene un formato de URL válido.");
        }

        String scheme = uri.getScheme();
        if (scheme == null || !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("El enlace de YouTube debe utilizar https://.");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("El enlace de YouTube no contiene un dominio válido.");
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);

        Map<String, String> queryParams = parseQueryParams(uri.getRawQuery());
        List<String> segments = splitPathSegments(uri.getRawPath());

        if ("youtu.be".equals(normalizedHost) || "www.youtu.be".equals(normalizedHost)) {
            if (segments.isEmpty()) {
                throw new IllegalArgumentException("El enlace corto youtu.be no contiene un identificador de video.");
            }
            String listId = queryParams.get("list");
            if (listId != null && PLAYLIST_ID_PATTERN.matcher(listId).matches()) {
                return ParsedYouTubeSource.builder()
                        .mode(YouTubeSourceMode.PLAYLIST)
                        .playlistId(listId)
                        .videoId(isValidVideoId(segments.get(0)) ? segments.get(0) : null)
                        .build();
            }
            String candidateId = segments.get(0);
            if (!isValidVideoId(candidateId)) {
                throw new IllegalArgumentException("El identificador del video de YouTube no es válido.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.SINGLE_VIDEO)
                    .videoId(candidateId)
                    .build();
        }

        if (!YOUTUBE_HOSTS.contains(normalizedHost)) {
            throw new IllegalArgumentException("El dominio del enlace no corresponde a YouTube oficial.");
        }

        if (segments.isEmpty()) {
            throw new IllegalArgumentException("El enlace de YouTube no apunta a un video, lista ni canal específico.");
        }

        String first = segments.get(0);

        // 1. /playlist?list=...
        if ("playlist".equalsIgnoreCase(first)) {
            String listId = queryParams.get("list");
            if (listId == null || !PLAYLIST_ID_PATTERN.matcher(listId).matches()) {
                throw new IllegalArgumentException("El enlace de lista de reproducción de YouTube no incluye un parámetro 'list' válido.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.PLAYLIST)
                    .playlistId(listId)
                    .build();
        }

        // 2. /watch?v=...(&list=...)
        if ("watch".equalsIgnoreCase(first)) {
            String listId = queryParams.get("list");
            String vId = queryParams.get("v");
            if (listId != null && PLAYLIST_ID_PATTERN.matcher(listId).matches()) {
                return ParsedYouTubeSource.builder()
                        .mode(YouTubeSourceMode.PLAYLIST)
                        .playlistId(listId)
                        .videoId(isValidVideoId(vId) ? vId : null)
                        .build();
            }
            if (!isValidVideoId(vId)) {
                throw new IllegalArgumentException("El enlace de YouTube no contiene un identificador de video válido.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.SINGLE_VIDEO)
                    .videoId(vId)
                    .build();
        }

        // 3. /shorts/{id}, /live/{id}, /embed/{id}, /v/{id}
        if ("shorts".equalsIgnoreCase(first)
                || "live".equalsIgnoreCase(first)
                || "embed".equalsIgnoreCase(first)
                || "v".equalsIgnoreCase(first)) {
            if (segments.size() < 2 || !isValidVideoId(segments.get(1))) {
                throw new IllegalArgumentException("El enlace de YouTube (" + first + ") no contiene un identificador de video válido.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.SINGLE_VIDEO)
                    .videoId(segments.get(1))
                    .build();
        }

        // 4. /@handle (con o sin /videos, /shorts, /featured, /streams)
        if (first.startsWith("@")) {
            if (!HANDLE_PATTERN.matcher(first).matches()) {
                throw new IllegalArgumentException("El identificador de canal (@handle) de YouTube no es válido.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.CHANNEL)
                    .channelLookupType(ChannelLookupType.HANDLE)
                    .channelIdentifier(first)
                    .build();
        }

        // 5. /channel/UC...
        if ("channel".equalsIgnoreCase(first)) {
            if (segments.size() < 2 || !CHANNEL_ID_PATTERN.matcher(segments.get(1)).matches()) {
                throw new IllegalArgumentException("El identificador de canal (/channel/UC...) de YouTube no es válido.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.CHANNEL)
                    .channelLookupType(ChannelLookupType.CHANNEL_ID)
                    .channelIdentifier(segments.get(1))
                    .build();
        }

        // 6. /user/{username}
        if ("user".equalsIgnoreCase(first)) {
            if (segments.size() < 2 || !SLUG_IDENTIFIER_PATTERN.matcher(segments.get(1)).matches()) {
                throw new IllegalArgumentException("El nombre de usuario (/user/...) de YouTube no es válido.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.CHANNEL)
                    .channelLookupType(ChannelLookupType.USERNAME)
                    .channelIdentifier(segments.get(1))
                    .build();
        }

        // 7. /c/{custom}
        if ("c".equalsIgnoreCase(first)) {
            if (segments.size() < 2 || !SLUG_IDENTIFIER_PATTERN.matcher(segments.get(1)).matches()) {
                throw new IllegalArgumentException("La ruta personalizada (/c/...) del canal de YouTube no es válida.");
            }
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.CHANNEL)
                    .channelLookupType(ChannelLookupType.CUSTOM)
                    .channelIdentifier(segments.get(1))
                    .build();
        }

        // 8. Ruta personalizada directa /{customName}
        if (!RESERVED_ROOT_SEGMENTS.contains(first.toLowerCase(Locale.ROOT))
                && SLUG_IDENTIFIER_PATTERN.matcher(first).matches()) {
            return ParsedYouTubeSource.builder()
                    .mode(YouTubeSourceMode.CHANNEL)
                    .channelLookupType(ChannelLookupType.CUSTOM)
                    .channelIdentifier(first)
                    .build();
        }

        throw new IllegalArgumentException("Formato de enlace de YouTube no reconocido.");
    }

    private static List<String> splitPathSegments(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return List.of();
        }
        return Arrays.stream(rawPath.split("/"))
                .filter(s -> !s.isBlank())
                .map(s -> URLDecoder.decode(s, StandardCharsets.UTF_8))
                .collect(Collectors.toList());
    }

    private static Map<String, String> parseQueryParams(String rawQuery) {
        Map<String, String> params = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return params;
        }
        for (String pair : rawQuery.split("&")) {
            if (pair.isBlank()) {
                continue;
            }
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String val = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                params.putIfAbsent(key, val);
            }
        }
        return params;
    }
}
