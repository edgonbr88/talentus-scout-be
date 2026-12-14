package com.talentus.scout.service.youtube;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentus.scout.domain.entity.Athlete;
import com.talentus.scout.domain.enums.YouTubeSourceMode;
import com.talentus.scout.exception.YouTubeIntegrationException;
import com.talentus.scout.repository.AthleteRepository;
import com.talentus.scout.web.dto.youtube.YouTubeMediaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class YouTubeMediaServiceTest {

    @Mock
    private AthleteRepository athleteRepository;

    private RestTemplate restTemplate;
    private MockRestServiceServer mockServer;
    private MutableClock mutableClock;

    private static class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        mockServer = MockRestServiceServer.createServer(restTemplate);
        mutableClock = new MutableClock(Instant.parse("2026-12-14T12:00:00Z"));
    }

    private YouTubeMediaService createService(String apiKey) {
        return new YouTubeMediaService(
                athleteRepository,
                new ObjectMapper(),
                restTemplate,
                mutableClock,
                apiKey,
                "https://www.googleapis.com/youtube/v3",
                "https://www.youtube.com/oembed",
                "https://www.youtube.com/feeds/videos.xml",
                30,
                20
        );
    }

    @Test
    void getAthleteYouTubeMedia_SingleVideoWithApiKey_MapsMetadataAndEmbeddableFalse() {
        UUID athleteId = UUID.randomUUID();
        when(athleteRepository.findById(athleteId)).thenReturn(Optional.of(
                Athlete.builder().id(athleteId).youtubeUrl("https://youtu.be/dQw4w9WgXcQ").build()
        ));

        mockServer.expect(requestTo(containsString("/videos?part=snippet,contentDetails,status&id=dQw4w9WgXcQ")))
                .andRespond(withSuccess("""
                        {
                          "items": [{
                            "id": "dQw4w9WgXcQ",
                            "snippet": {
                              "title": "Highlights Torneo Apertura Sub-17",
                              "channelTitle": "Gabriel Pérez 10",
                              "publishedAt": "2026-11-10T18:30:00Z",
                              "thumbnails": {
                                "high": { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" }
                              }
                            },
                            "contentDetails": { "duration": "PT4M15S" },
                            "status": { "embeddable": false, "privacyStatus": "public" }
                          }]
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeMediaService service = createService("test-yt-key");
        YouTubeMediaResponse response = service.getAthleteYouTubeMedia(athleteId, null);

        assertEquals(YouTubeSourceMode.SINGLE_VIDEO, response.getMode());
        assertEquals("Gabriel Pérez 10", response.getSourceTitle());
        assertFalse(response.isHasMore());
        assertEquals(1, response.getVideos().size());
        assertEquals("dQw4w9WgXcQ", response.getVideos().get(0).getVideoId());
        assertEquals(255, response.getVideos().get(0).getDurationSeconds());
        assertFalse(response.getVideos().get(0).isEmbeddable());
        mockServer.verify();
    }

    @Test
    void getAthleteYouTubeMedia_ChannelHandleWithApiKey_CachesFor30MinutesAndSupportsPagination() {
        UUID athleteId = UUID.randomUUID();
        when(athleteRepository.findById(athleteId)).thenReturn(Optional.of(
                Athlete.builder().id(athleteId).youtubeUrl("https://www.youtube.com/@GabrielPerez10").build()
        ));

        // 1. Resolve @handle -> uploads playlist UU1234567890
        mockServer.expect(requestTo(containsString("/channels?part=snippet,contentDetails&forHandle=@GabrielPerez10")))
                .andRespond(withSuccess("""
                        {
                          "items": [{
                            "snippet": { "title": "Canal Oficial Gabriel Pérez" },
                            "contentDetails": { "relatedPlaylists": { "uploads": "UU1234567890" } }
                          }]
                        }
                        """, MediaType.APPLICATION_JSON));

        // 2. Fetch page 1 of playlistItems
        mockServer.expect(requestTo(containsString("/playlistItems?part=snippet,contentDetails&playlistId=UU1234567890&maxResults=20")))
                .andRespond(withSuccess("""
                        {
                          "nextPageToken": "NEXT_TOKEN_P2",
                          "items": [
                            {
                              "snippet": { "title": "Partido vs Caracas FC" },
                              "contentDetails": { "videoId": "vid11111111" }
                            },
                            {
                              "snippet": { "title": "Private video" },
                              "contentDetails": { "videoId": "priv2222222" }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        // 3. Enrich video details
        mockServer.expect(requestTo(containsString("/videos?part=snippet,contentDetails,status&id=vid11111111")))
                .andRespond(withSuccess("""
                        {
                          "items": [{
                            "id": "vid11111111",
                            "snippet": {
                              "title": "Partido vs Caracas FC",
                              "publishedAt": "2026-10-01T15:00:00Z",
                              "thumbnails": { "high": { "url": "https://i.ytimg.com/vi/vid11111111/hqdefault.jpg" } }
                            },
                            "contentDetails": { "duration": "PT1H2M3S" },
                            "status": { "embeddable": true, "privacyStatus": "public" }
                          }]
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeMediaService service = createService("test-yt-key");
        YouTubeMediaResponse page1 = service.getAthleteYouTubeMedia(athleteId, null);

        assertEquals(YouTubeSourceMode.CHANNEL, page1.getMode());
        assertEquals("Canal Oficial Gabriel Pérez", page1.getSourceTitle());
        assertTrue(page1.isHasMore());
        assertEquals("NEXT_TOKEN_P2", page1.getNextPageToken());
        assertEquals(1, page1.getVideos().size());
        assertEquals(3723, page1.getVideos().get(0).getDurationSeconds());

        // Second call after 15 minutes MUST hit cache (0 additional HTTP calls!)
        mutableClock.advance(Duration.ofMinutes(15));
        YouTubeMediaResponse cachedPage1 = service.getAthleteYouTubeMedia(athleteId, null);
        assertSame(page1, cachedPage1);

        mockServer.verify();
    }

    @Test
    void getAthleteYouTubeMedia_WithoutApiKey_SupportsSingleVideoOembedAndChannelIdRssAnd503OnHandle() {
        UUID singleId = UUID.randomUUID();
        when(athleteRepository.findById(singleId)).thenReturn(Optional.of(
                Athlete.builder().id(singleId).youtubeUrl("https://www.youtube.com/watch?v=9bZkp7q19f0").build()
        ));

        mockServer.expect(requestTo(containsString("oembed")))
                .andRespond(withSuccess("""
                        {
                          "title": "Gol de Tiro Libre",
                          "author_name": "Mateo Rivas",
                          "thumbnail_url": "https://i.ytimg.com/vi/9bZkp7q19f0/hqdefault.jpg"
                        }
                        """, MediaType.APPLICATION_JSON));

        YouTubeMediaService serviceNoKey = createService("");
        YouTubeMediaResponse singleResp = serviceNoKey.getAthleteYouTubeMedia(singleId, null);
        assertEquals("Gol de Tiro Libre", singleResp.getVideos().get(0).getTitle());
        assertTrue(singleResp.getVideos().get(0).isEmbeddable());
        mockServer.verify();

        // Channel UC... via Atom RSS
        mockServer.reset();
        UUID channelId = UUID.randomUUID();
        when(athleteRepository.findById(channelId)).thenReturn(Optional.of(
                Athlete.builder().id(channelId).youtubeUrl("https://www.youtube.com/channel/UC_x5XG1OV2P6uZZ5FSM9Ttw").build()
        ));
        mockServer.expect(requestTo(containsString("feeds/videos.xml?channel_id=UC_x5XG1OV2P6uZZ5FSM9Ttw")))
                .andRespond(withSuccess("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015"
                              xmlns:media="http://search.yahoo.com/mrss/"
                              xmlns="http://www.w3.org/2005/Atom">
                          <title>Canal RSS Atleta</title>
                          <entry>
                            <yt:videoId>aqz-KE-bpKQ</yt:videoId>
                            <title>Resumen Final Estatal</title>
                            <published>2026-11-20T10:00:00+00:00</published>
                            <media:group>
                              <media:thumbnail url="https://i.ytimg.com/vi/aqz-KE-bpKQ/hqdefault.jpg" />
                            </media:group>
                          </entry>
                        </feed>
                        """, MediaType.APPLICATION_ATOM_XML));

        YouTubeMediaResponse rssResp = serviceNoKey.getAthleteYouTubeMedia(channelId, null);
        assertEquals(YouTubeSourceMode.CHANNEL, rssResp.getMode());
        assertEquals("Canal RSS Atleta", rssResp.getSourceTitle());
        assertEquals(1, rssResp.getVideos().size());
        assertEquals("aqz-KE-bpKQ", rssResp.getVideos().get(0).getVideoId());
        mockServer.verify();

        // @handle without API key -> 503 YOUTUBE_API_KEY_REQUIRED
        UUID handleId = UUID.randomUUID();
        when(athleteRepository.findById(handleId)).thenReturn(Optional.of(
                Athlete.builder().id(handleId).youtubeUrl("https://www.youtube.com/@CanalSinKey").build()
        ));
        YouTubeIntegrationException ex = assertThrows(
                YouTubeIntegrationException.class,
                () -> serviceNoKey.getAthleteYouTubeMedia(handleId, null)
        );
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertEquals("YOUTUBE_API_KEY_REQUIRED", ex.getErrorCode());
    }

    @Test
    void getAthleteYouTubeMedia_QuotaExceeded403_Throws503YouTubeIntegrationException() {
        UUID athleteId = UUID.randomUUID();
        when(athleteRepository.findById(athleteId)).thenReturn(Optional.of(
                Athlete.builder().id(athleteId).youtubeUrl("https://youtu.be/dQw4w9WgXcQ").build()
        ));

        mockServer.expect(requestTo(containsString("/videos")))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("{\"error\":{\"message\":\"quotaExceeded\"}}"));

        YouTubeMediaService service = createService("test-yt-key");
        YouTubeIntegrationException ex = assertThrows(
                YouTubeIntegrationException.class,
                () -> service.getAthleteYouTubeMedia(athleteId, null)
        );
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertEquals("YOUTUBE_QUOTA_EXCEEDED", ex.getErrorCode());
    }
}
