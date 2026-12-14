package com.talentus.scout.service.youtube;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.enums.YouTubeSourceMode;
import com.talentus.scout.exception.ResourceNotFoundException;
import com.talentus.scout.exception.YouTubeIntegrationException;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.service.youtube.YouTubeUrlParser.ChannelLookupType;
import com.talentus.scout.service.youtube.YouTubeUrlParser.ParsedYouTubeSource;
import com.talentus.scout.web.dto.youtube.YouTubeMediaResponse;
import com.talentus.scout.web.dto.youtube.YouTubeVideoItemDto;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
public class YouTubeMediaService {

    private static final Pattern PAGE_TOKEN_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,120}$");
    private static final int MAX_CACHE_ENTRIES = 512;
    private static final String YT_NS = "http://www.youtube.com/xml/schemas/2015";
    private static final String MEDIA_NS = "http://search.yahoo.com/mrss/";

    private final AthleteRepository athleteRepository;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;
    private final Clock clock;
    private final String apiKey;
    private final String apiBaseUrl;
    private final String oembedUrl;
    private final String feedBaseUrl;
    private final Duration cacheTtl;
    private final int maxResults;

    private final ConcurrentHashMap<String, CacheEntry<YouTubeMediaResponse>> mediaCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CacheEntry<ResolvedChannelUploads>> channelCache = new ConcurrentHashMap<>();

    @Getter
    @AllArgsConstructor
    private static class CacheEntry<T> {
        private final T value;
        private final Instant expiresAt;
    }

    @Getter
    @AllArgsConstructor
    private static class ResolvedChannelUploads {
        private final String channelTitle;
        private final String uploadsPlaylistId;
    }

    @Autowired
    public YouTubeMediaService(
            AthleteRepository athleteRepository,
            ObjectMapper objectMapper,
            @Value("${talentus.youtube.api-key:}") String apiKey,
            @Value("${talentus.youtube.api-base-url:https://www.googleapis.com/youtube/v3}") String apiBaseUrl,
            @Value("${talentus.youtube.oembed-url:https://www.youtube.com/oembed}") String oembedUrl,
            @Value("${talentus.youtube.feed-base-url:https://www.youtube.com/feeds/videos.xml}") String feedBaseUrl,
            @Value("${talentus.youtube.cache-ttl-minutes:30}") long cacheTtlMinutes,
            @Value("${talentus.youtube.max-results:20}") int maxResults
    ) {
        this(
                athleteRepository,
                objectMapper,
                createDefaultRestTemplate(),
                Clock.systemUTC(),
                apiKey,
                apiBaseUrl,
                oembedUrl,
                feedBaseUrl,
                cacheTtlMinutes,
                maxResults
        );
    }

    public YouTubeMediaService(
            AthleteRepository athleteRepository,
            ObjectMapper objectMapper,
            RestTemplate restTemplate,
            Clock clock,
            String apiKey,
            String apiBaseUrl,
            String oembedUrl,
            String feedBaseUrl,
            long cacheTtlMinutes,
            int maxResults
    ) {
        this.athleteRepository = athleteRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.restTemplate = restTemplate != null ? restTemplate : createDefaultRestTemplate();
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.apiBaseUrl = stripTrailingSlash(apiBaseUrl);
        this.oembedUrl = oembedUrl;
        this.feedBaseUrl = feedBaseUrl;
        this.cacheTtl = Duration.ofMinutes(Math.max(1, cacheTtlMinutes));
        this.maxResults = Math.min(50, Math.max(1, maxResults));
    }

    private static RestTemplate createDefaultRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(6));
        return new RestTemplate(factory);
    }

    public void clearCache() {
        mediaCache.clear();
        channelCache.clear();
    }

    public YouTubeMediaResponse getAthleteYouTubeMedia(UUID athleteId, String rawPageToken) {
        Athlete athlete = athleteRepository.findById(athleteId)
                .filter(a -> a.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Atleta no encontrado."));

        String rawYoutubeUrl = athlete.getYoutubeUrl();
        if (rawYoutubeUrl == null || rawYoutubeUrl.isBlank()) {
            throw new ResourceNotFoundException("El atleta no posee un enlace de YouTube registrado.");
        }

        String normalizedPageToken = normalizePageToken(rawPageToken);
        ParsedYouTubeSource parsed = YouTubeUrlParser.parse(rawYoutubeUrl);

        String cacheKey = parsed.getCanonicalKey() + "|page=" + (normalizedPageToken != null ? normalizedPageToken : "");
        Instant now = clock.instant();

        CacheEntry<YouTubeMediaResponse> cached = mediaCache.get(cacheKey);
        if (cached != null && cached.getExpiresAt().isAfter(now)) {
            log.debug("Retornando listado YouTube desde caché (key={})", cacheKey);
            return cached.getValue();
        }

        YouTubeMediaResponse resolved = resolveSource(parsed, normalizedPageToken);
        putInCache(mediaCache, cacheKey, resolved, now.plus(cacheTtl));
        return resolved;
    }

    private YouTubeMediaResponse resolveSource(ParsedYouTubeSource parsed, String pageToken) {
        boolean hasApiKey = !apiKey.isBlank();

        return switch (parsed.getMode()) {
            case SINGLE_VIDEO -> hasApiKey
                    ? fetchSingleVideoViaApi(parsed.getVideoId())
                    : fetchSingleVideoWithoutApiKey(parsed.getVideoId());
            case PLAYLIST -> hasApiKey
                    ? fetchPlaylistViaApi(parsed.getPlaylistId(), null, YouTubeSourceMode.PLAYLIST, pageToken, parsed.getVideoId())
                    : fetchFeedWithoutApiKey("playlist_id", parsed.getPlaylistId(), YouTubeSourceMode.PLAYLIST);
            case CHANNEL -> hasApiKey
                    ? fetchChannelViaApi(parsed, pageToken)
                    : fetchChannelWithoutApiKey(parsed);
        };
    }

    private YouTubeMediaResponse fetchSingleVideoViaApi(String videoId) {
        String url = UriComponentsBuilder.fromUriString(apiBaseUrl + "/videos")
                .queryParam("part", "snippet,contentDetails,status")
                .queryParam("id", videoId)
                .queryParam("key", apiKey)
                .build()
                .toUriString();

        JsonNode root = executeJsonGet(url);
        JsonNode items = root.path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw new ResourceNotFoundException("El video de YouTube configurado no está disponible o es privado.");
        }

        JsonNode item = items.get(0);
        YouTubeVideoItemDto dto = mapVideoNode(videoId, item.path("snippet"), item.path("contentDetails"), item.path("status"));
        String channelTitle = textOrNull(item.path("snippet").path("channelTitle"));

        return YouTubeMediaResponse.builder()
                .mode(YouTubeSourceMode.SINGLE_VIDEO)
                .sourceTitle(channelTitle != null ? channelTitle : dto.getTitle())
                .videos(List.of(dto))
                .nextPageToken(null)
                .hasMore(false)
                .build();
    }

    private YouTubeMediaResponse fetchSingleVideoWithoutApiKey(String videoId) {
        String fallbackThumb = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
        String title = "Video destacado del atleta";
        String authorName = null;

        try {
            String watchUrl = "https://www.youtube.com/watch?v=" + videoId;
            String url = UriComponentsBuilder.fromUriString(oembedUrl)
                    .queryParam("url", watchUrl)
                    .queryParam("format", "json")
                    .build()
                    .toUriString();
            ResponseEntity<String> resp = restTemplate.getForEntity(url, String.class);
            if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                JsonNode node = objectMapper.readTree(resp.getBody());
                String oembedTitle = textOrNull(node.path("title"));
                String oembedThumb = textOrNull(node.path("thumbnail_url"));
                authorName = textOrNull(node.path("author_name"));
                if (oembedTitle != null) {
                    title = oembedTitle;
                }
                if (oembedThumb != null && oembedThumb.startsWith("https://")) {
                    fallbackThumb = oembedThumb;
                }
            }
        } catch (Exception ex) {
            log.debug("No se pudo enriquecer video {} vía oEmbed ({}); usando metadatos seguros por defecto.", videoId, ex.getMessage());
        }

        YouTubeVideoItemDto item = YouTubeVideoItemDto.builder()
                .videoId(videoId)
                .title(title)
                .thumbnailUrl(fallbackThumb)
                .embeddable(true)
                .build();

        return YouTubeMediaResponse.builder()
                .mode(YouTubeSourceMode.SINGLE_VIDEO)
                .sourceTitle(authorName != null ? authorName : title)
                .videos(List.of(item))
                .nextPageToken(null)
                .hasMore(false)
                .build();
    }

    private YouTubeMediaResponse fetchChannelViaApi(ParsedYouTubeSource parsed, String pageToken) {
        String channelKey = parsed.getCanonicalKey();
        Instant now = clock.instant();
        CacheEntry<ResolvedChannelUploads> cachedChannel = channelCache.get(channelKey);
        ResolvedChannelUploads resolvedUploads;

        if (cachedChannel != null && cachedChannel.getExpiresAt().isAfter(now)) {
            resolvedUploads = cachedChannel.getValue();
        } else {
            resolvedUploads = resolveChannelUploadsViaApi(parsed);
            putInCache(channelCache, channelKey, resolvedUploads, now.plus(cacheTtl));
        }

        return fetchPlaylistViaApi(
                resolvedUploads.getUploadsPlaylistId(),
                resolvedUploads.getChannelTitle(),
                YouTubeSourceMode.CHANNEL,
                pageToken,
                null
        );
    }

    private ResolvedChannelUploads resolveChannelUploadsViaApi(ParsedYouTubeSource parsed) {
        ChannelLookupType type = parsed.getChannelLookupType();
        String identifier = parsed.getChannelIdentifier();

        JsonNode channelItem = switch (type) {
            case CHANNEL_ID -> fetchFirstChannelItem("id", identifier);
            case HANDLE -> fetchFirstChannelItem("forHandle", identifier);
            case USERNAME -> fetchFirstChannelItem("forUsername", identifier);
            case CUSTOM -> {
                JsonNode byHandle = fetchFirstChannelItem("forHandle", "@" + identifier);
                if (byHandle != null) {
                    yield byHandle;
                }
                JsonNode byUser = fetchFirstChannelItem("forUsername", identifier);
                if (byUser != null) {
                    yield byUser;
                }
                String searchedChannelId = searchChannelIdViaApi(identifier);
                yield searchedChannelId != null ? fetchFirstChannelItem("id", searchedChannelId) : null;
            }
        };

        if (channelItem == null) {
            throw new ResourceNotFoundException("No se encontró el canal de YouTube configurado en la ficha del atleta.");
        }

        String uploadsId = textOrNull(channelItem.path("contentDetails").path("relatedPlaylists").path("uploads"));
        String channelTitle = textOrNull(channelItem.path("snippet").path("title"));
        if (uploadsId == null) {
            throw new ResourceNotFoundException("El canal de YouTube no cuenta con una lista pública de videos subidos.");
        }

        return new ResolvedChannelUploads(channelTitle, uploadsId);
    }

    private JsonNode fetchFirstChannelItem(String filterParam, String filterValue) {
        String url = UriComponentsBuilder.fromUriString(apiBaseUrl + "/channels")
                .queryParam("part", "snippet,contentDetails")
                .queryParam(filterParam, filterValue)
                .queryParam("key", apiKey)
                .build()
                .toUriString();
        JsonNode root = executeJsonGet(url);
        JsonNode items = root.path("items");
        return (items.isArray() && !items.isEmpty()) ? items.get(0) : null;
    }

    private String searchChannelIdViaApi(String query) {
        String url = UriComponentsBuilder.fromUriString(apiBaseUrl + "/search")
                .queryParam("part", "snippet")
                .queryParam("type", "channel")
                .queryParam("q", query)
                .queryParam("maxResults", 1)
                .queryParam("key", apiKey)
                .build()
                .toUriString();
        JsonNode root = executeJsonGet(url);
        JsonNode items = root.path("items");
        if (items.isArray() && !items.isEmpty()) {
            return textOrNull(items.get(0).path("snippet").path("channelId"));
        }
        return null;
    }

    private YouTubeMediaResponse fetchPlaylistViaApi(
            String playlistId,
            String knownSourceTitle,
            YouTubeSourceMode mode,
            String pageToken,
            String preferredFirstVideoId
    ) {
        String sourceTitle = knownSourceTitle;
        if (sourceTitle == null && pageToken == null) {
            sourceTitle = fetchPlaylistTitleOptional(playlistId);
        }

        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(apiBaseUrl + "/playlistItems")
                .queryParam("part", "snippet,contentDetails")
                .queryParam("playlistId", playlistId)
                .queryParam("maxResults", maxResults)
                .queryParam("key", apiKey);
        if (pageToken != null) {
            builder.queryParam("pageToken", pageToken);
        }

        JsonNode playlistRoot;
        try {
            playlistRoot = executeJsonGet(builder.build().toUriString());
        } catch (YouTubeIntegrationException ex) {
            // Un canal recién creado sin ningún video público retorna 404 en su playlist "UU..."
            if (mode == YouTubeSourceMode.CHANNEL && "YOUTUBE_NOT_FOUND".equals(ex.getErrorCode())) {
                return YouTubeMediaResponse.builder()
                        .mode(mode)
                        .sourceTitle(sourceTitle)
                        .videos(List.of())
                        .nextPageToken(null)
                        .hasMore(false)
                        .build();
            }
            throw ex;
        }

        String nextPageToken = textOrNull(playlistRoot.path("nextPageToken"));
        JsonNode items = playlistRoot.path("items");
        if (!items.isArray() || items.isEmpty()) {
            return YouTubeMediaResponse.builder()
                    .mode(mode)
                    .sourceTitle(sourceTitle)
                    .videos(List.of())
                    .nextPageToken(null)
                    .hasMore(false)
                    .build();
        }

        Map<String, JsonNode> playlistSnippetsByVideoId = new LinkedHashMap<>();
        for (JsonNode item : items) {
            String videoId = textOrNull(item.path("contentDetails").path("videoId"));
            if (videoId == null) {
                videoId = textOrNull(item.path("snippet").path("resourceId").path("videoId"));
            }
            if (!YouTubeUrlParser.isValidVideoId(videoId)) {
                continue;
            }
            String itemTitle = textOrNull(item.path("snippet").path("title"));
            if ("Private video".equalsIgnoreCase(itemTitle) || "Deleted video".equalsIgnoreCase(itemTitle)) {
                continue;
            }
            playlistSnippetsByVideoId.putIfAbsent(videoId, item.path("snippet"));
            if (sourceTitle == null) {
                sourceTitle = textOrNull(item.path("snippet").path("channelTitle"));
            }
        }

        if (playlistSnippetsByVideoId.isEmpty()) {
            return YouTubeMediaResponse.builder()
                    .mode(mode)
                    .sourceTitle(sourceTitle)
                    .videos(List.of())
                    .nextPageToken(nextPageToken)
                    .hasMore(nextPageToken != null)
                    .build();
        }

        Map<String, YouTubeVideoItemDto> enrichedById = fetchVideoDetailsBatch(new ArrayList<>(playlistSnippetsByVideoId.keySet()));
        List<YouTubeVideoItemDto> resultVideos = new ArrayList<>();
        for (Map.Entry<String, JsonNode> entry : playlistSnippetsByVideoId.entrySet()) {
            String vid = entry.getKey();
            YouTubeVideoItemDto enriched = enrichedById.get(vid);
            if (enriched != null) {
                resultVideos.add(enriched);
            }
        }

        if (preferredFirstVideoId != null && pageToken == null && resultVideos.size() > 1) {
            for (int i = 1; i < resultVideos.size(); i++) {
                if (preferredFirstVideoId.equals(resultVideos.get(i).getVideoId())) {
                    YouTubeVideoItemDto target = resultVideos.remove(i);
                    resultVideos.add(0, target);
                    break;
                }
            }
        }

        return YouTubeMediaResponse.builder()
                .mode(mode)
                .sourceTitle(sourceTitle)
                .videos(resultVideos)
                .nextPageToken(nextPageToken)
                .hasMore(nextPageToken != null)
                .build();
    }

    private String fetchPlaylistTitleOptional(String playlistId) {
        try {
            String url = UriComponentsBuilder.fromUriString(apiBaseUrl + "/playlists")
                    .queryParam("part", "snippet")
                    .queryParam("id", playlistId)
                    .queryParam("key", apiKey)
                    .build()
                    .toUriString();
            JsonNode root = executeJsonGet(url);
            JsonNode items = root.path("items");
            if (items.isArray() && !items.isEmpty()) {
                return textOrNull(items.get(0).path("snippet").path("title"));
            }
        } catch (Exception ex) {
            log.debug("No se pudo resolver título opcional de playlist {}: {}", playlistId, ex.getMessage());
        }
        return null;
    }

    private Map<String, YouTubeVideoItemDto> fetchVideoDetailsBatch(List<String> videoIds) {
        String csvIds = String.join(",", videoIds);
        String url = UriComponentsBuilder.fromUriString(apiBaseUrl + "/videos")
                .queryParam("part", "snippet,contentDetails,status")
                .queryParam("id", csvIds)
                .queryParam("key", apiKey)
                .build()
                .toUriString();

        JsonNode root = executeJsonGet(url);
        JsonNode items = root.path("items");
        Map<String, YouTubeVideoItemDto> map = new HashMap<>();
        if (items.isArray()) {
            for (JsonNode item : items) {
                String id = textOrNull(item.path("id"));
                if (YouTubeUrlParser.isValidVideoId(id)) {
                    String privacyStatus = textOrNull(item.path("status").path("privacyStatus"));
                    if ("private".equalsIgnoreCase(privacyStatus)) {
                        continue;
                    }
                    map.put(id, mapVideoNode(id, item.path("snippet"), item.path("contentDetails"), item.path("status")));
                }
            }
        }
        return map;
    }

    private YouTubeMediaResponse fetchChannelWithoutApiKey(ParsedYouTubeSource parsed) {
        if (parsed.getChannelLookupType() == ChannelLookupType.CHANNEL_ID) {
            return fetchFeedWithoutApiKey("channel_id", parsed.getChannelIdentifier(), YouTubeSourceMode.CHANNEL);
        }
        throw new YouTubeIntegrationException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "YOUTUBE_API_KEY_REQUIRED",
                "El listado de canales de YouTube (@handle) requiere configurar YOUTUBE_API_KEY en el servidor."
        );
    }

    private YouTubeMediaResponse fetchFeedWithoutApiKey(String paramName, String paramValue, YouTubeSourceMode mode) {
        String url = UriComponentsBuilder.fromUriString(feedBaseUrl)
                .queryParam(paramName, paramValue)
                .build()
                .toUriString();
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(url, String.class);
            String xml = resp.getBody();
            if (!resp.getStatusCode().is2xxSuccessful() || xml == null || xml.isBlank()) {
                throw new YouTubeIntegrationException(
                        HttpStatus.BAD_GATEWAY,
                        "YOUTUBE_FEED_UNAVAILABLE",
                        "No fue posible consultar el listado público de videos en este momento."
                );
            }
            return parseAtomFeed(xml, mode);
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode().value() == 404) {
                throw new ResourceNotFoundException("La lista o canal de YouTube configurado no existe o no es público.");
            }
            throw new YouTubeIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "YOUTUBE_FEED_ERROR",
                    "Error al consultar el listado público de YouTube.",
                    ex
            );
        } catch (YouTubeIntegrationException | ResourceNotFoundException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new YouTubeIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "YOUTUBE_FEED_PARSE_ERROR",
                    "No fue posible procesar los videos del canal o lista de YouTube.",
                    ex
            );
        }
    }

    private YouTubeMediaResponse parseAtomFeed(String xml, YouTubeSourceMode mode) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
        dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        dbf.setXIncludeAware(false);
        dbf.setExpandEntityReferences(false);

        DocumentBuilder db = dbf.newDocumentBuilder();
        Document doc = db.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        Element root = doc.getDocumentElement();
        String feedTitle = firstChildText(root, "title");
        NodeList entries = root.getElementsByTagName("entry");

        List<YouTubeVideoItemDto> videos = new ArrayList<>();
        int limit = Math.min(entries.getLength(), maxResults);
        for (int i = 0; i < limit; i++) {
            Element entry = (Element) entries.item(i);
            String videoId = firstNsChildText(entry, YT_NS, "videoId");
            if (!YouTubeUrlParser.isValidVideoId(videoId)) {
                continue;
            }
            String title = firstChildText(entry, "title");
            String publishedRaw = firstChildText(entry, "published");
            Instant publishedAt = parseInstantSafe(publishedRaw);
            String thumbUrl = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
            NodeList thumbs = entry.getElementsByTagNameNS(MEDIA_NS, "thumbnail");
            if (thumbs.getLength() > 0) {
                String attrUrl = ((Element) thumbs.item(0)).getAttribute("url");
                if (attrUrl != null && attrUrl.startsWith("https://")) {
                    thumbUrl = attrUrl;
                }
            }

            videos.add(YouTubeVideoItemDto.builder()
                    .videoId(videoId)
                    .title(title != null ? title : "Video deportivo")
                    .thumbnailUrl(thumbUrl)
                    .publishedAt(publishedAt)
                    .durationSeconds(null)
                    .embeddable(true)
                    .build());
        }

        return YouTubeMediaResponse.builder()
                .mode(mode)
                .sourceTitle(feedTitle)
                .videos(videos)
                .nextPageToken(null)
                .hasMore(false)
                .build();
    }

    private JsonNode executeJsonGet(String url) {
        try {
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                throw new YouTubeIntegrationException(
                        HttpStatus.BAD_GATEWAY,
                        "YOUTUBE_UPSTREAM_ERROR",
                        "Respuesta inválida del servicio de videos de YouTube."
                );
            }
            return objectMapper.readTree(response.getBody());
        } catch (HttpStatusCodeException ex) {
            int code = ex.getStatusCode().value();
            if (code == 404) {
                throw new YouTubeIntegrationException(
                        HttpStatus.NOT_FOUND,
                        "YOUTUBE_NOT_FOUND",
                        "El recurso de YouTube solicitado no fue encontrado."
                );
            }
            if (code == 403 || code == 429) {
                log.warn("Cuota o acceso restringido en YouTube Data API v3 (HTTP {})", code);
                throw new YouTubeIntegrationException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "YOUTUBE_QUOTA_EXCEEDED",
                        "El servicio de listado de YouTube alcanzó su límite temporal de consultas. Intenta nuevamente en unos minutos.",
                        ex
                );
            }
            log.warn("Error HTTP {} al consultar YouTube Data API v3", code);
            throw new YouTubeIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "YOUTUBE_API_HTTP_ERROR",
                    "No fue posible obtener los videos desde YouTube en este momento.",
                    ex
            );
        } catch (RestClientException ex) {
            log.warn("Fallo de red al consultar YouTube Data API v3: {}", ex.getMessage());
            throw new YouTubeIntegrationException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "YOUTUBE_NETWORK_ERROR",
                    "El servicio de YouTube no responde temporalmente. Por favor intenta de nuevo.",
                    ex
            );
        } catch (YouTubeIntegrationException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new YouTubeIntegrationException(
                    HttpStatus.BAD_GATEWAY,
                    "YOUTUBE_PARSE_ERROR",
                    "Error al procesar la respuesta de videos de YouTube.",
                    ex
            );
        }
    }

    private YouTubeVideoItemDto mapVideoNode(String videoId, JsonNode snippet, JsonNode contentDetails, JsonNode status) {
        String title = textOrNull(snippet.path("title"));
        String publishedRaw = textOrNull(snippet.path("publishedAt"));
        String durationRaw = textOrNull(contentDetails.path("duration"));
        boolean embeddable = status.path("embeddable").isMissingNode() || status.path("embeddable").asBoolean(true);
        String thumbnailUrl = resolveBestThumbnail(snippet.path("thumbnails"), videoId);

        return YouTubeVideoItemDto.builder()
                .videoId(videoId)
                .title(title != null ? title : "Video deportivo")
                .thumbnailUrl(thumbnailUrl)
                .publishedAt(parseInstantSafe(publishedRaw))
                .durationSeconds(parseIsoDurationSeconds(durationRaw))
                .embeddable(embeddable)
                .build();
    }

    private String resolveBestThumbnail(JsonNode thumbnailsNode, String videoId) {
        for (String key : List.of("maxres", "standard", "high", "medium", "default")) {
            String url = textOrNull(thumbnailsNode.path(key).path("url"));
            if (url != null && url.startsWith("https://")) {
                return url;
            }
        }
        return "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
    }

    static Integer parseIsoDurationSeconds(String isoDuration) {
        if (isoDuration == null || isoDuration.isBlank()) {
            return null;
        }
        try {
            if (isoDuration.startsWith("PT")) {
                long secs = Duration.parse(isoDuration).getSeconds();
                return secs >= 0 ? (int) secs : null;
            }
            if ("P0D".equalsIgnoreCase(isoDuration)) {
                return 0;
            }
        } catch (Exception ignored) {
            // Ignorar formatos no estándar
        }
        return null;
    }

    private static Instant parseInstantSafe(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (Exception ex) {
            try {
                return java.time.OffsetDateTime.parse(value).toInstant();
            } catch (Exception ignored) {
                return null;
            }
        }
    }

    private static String normalizePageToken(String rawPageToken) {
        if (rawPageToken == null || rawPageToken.isBlank()) {
            return null;
        }
        String trimmed = rawPageToken.trim();
        if (!PAGE_TOKEN_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("El parámetro pageToken contiene caracteres no permitidos.");
        }
        return trimmed;
    }

    private <T> void putInCache(ConcurrentHashMap<String, CacheEntry<T>> map, String key, T value, Instant expiresAt) {
        Instant now = clock.instant();
        if (map.size() >= MAX_CACHE_ENTRIES) {
            map.entrySet().removeIf(e -> !e.getValue().getExpiresAt().isAfter(now));
            if (map.size() >= MAX_CACHE_ENTRIES) {
                map.entrySet().stream()
                        .min(Comparator.comparing(e -> e.getValue().getExpiresAt()))
                        .map(Map.Entry::getKey)
                        .ifPresent(map::remove);
            }
        }
        map.put(key, new CacheEntry<>(value, expiresAt));
    }

    private static String firstChildText(Element parent, String localName) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element el) {
                String name = el.getLocalName() != null ? el.getLocalName() : el.getTagName();
                if (localName.equals(name)) {
                    String txt = el.getTextContent();
                    return txt != null && !txt.isBlank() ? txt.trim() : null;
                }
            }
        }
        return null;
    }

    private static String firstNsChildText(Element parent, String namespace, String localName) {
        NodeList list = parent.getElementsByTagNameNS(namespace, localName);
        if (list.getLength() > 0) {
            String txt = list.item(0).getTextContent();
            return txt != null && !txt.isBlank() ? txt.trim() : null;
        }
        return null;
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String val = node.asText();
        return (val != null && !val.isBlank()) ? val.trim() : null;
    }

    private static String stripTrailingSlash(String url) {
        if (url == null) {
            return "https://www.googleapis.com/youtube/v3";
        }
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
