package com.talentus.scout.service.youtube;

import com.talentus.scout.domain.enums.YouTubeSourceMode;
import com.talentus.scout.service.youtube.YouTubeUrlParser.ChannelLookupType;
import com.talentus.scout.service.youtube.YouTubeUrlParser.ParsedYouTubeSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class YouTubeUrlParserTest {

    @Test
    void parse_SingleVideoVariants_ExtractsExact11CharVideoId() {
        ParsedYouTubeSource watch = YouTubeUrlParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s");
        assertEquals(YouTubeSourceMode.SINGLE_VIDEO, watch.getMode());
        assertEquals("dQw4w9WgXcQ", watch.getVideoId());

        ParsedYouTubeSource shortLink = YouTubeUrlParser.parse("https://youtu.be/AbC_123-xYz?si=test123");
        assertEquals(YouTubeSourceMode.SINGLE_VIDEO, shortLink.getMode());
        assertEquals("AbC_123-xYz", shortLink.getVideoId());

        ParsedYouTubeSource shorts = YouTubeUrlParser.parse("https://m.youtube.com/shorts/9bZkp7q19f0");
        assertEquals(YouTubeSourceMode.SINGLE_VIDEO, shorts.getMode());
        assertEquals("9bZkp7q19f0", shorts.getVideoId());

        ParsedYouTubeSource live = YouTubeUrlParser.parse("https://youtube.com/live/jNQXAC9IVRw");
        assertEquals(YouTubeSourceMode.SINGLE_VIDEO, live.getMode());
        assertEquals("jNQXAC9IVRw", live.getVideoId());

        ParsedYouTubeSource embed = YouTubeUrlParser.parse("https://www.youtube.com/embed/aqz-KE-bpKQ");
        assertEquals(YouTubeSourceMode.SINGLE_VIDEO, embed.getMode());
        assertEquals("aqz-KE-bpKQ", embed.getVideoId());
    }

    @Test
    void parse_PlaylistAndWatchWithList_ClassifiesAsPlaylist() {
        ParsedYouTubeSource playlist = YouTubeUrlParser.parse("https://www.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI");
        assertEquals(YouTubeSourceMode.PLAYLIST, playlist.getMode());
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", playlist.getPlaylistId());
        assertNull(playlist.getVideoId());

        ParsedYouTubeSource watchWithList = YouTubeUrlParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI");
        assertEquals(YouTubeSourceMode.PLAYLIST, watchWithList.getMode());
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", watchWithList.getPlaylistId());
        assertEquals("dQw4w9WgXcQ", watchWithList.getVideoId());
    }

    @Test
    void parse_ChannelVariants_ExtractsLookupTypeAndIdentifier() {
        ParsedYouTubeSource handle = YouTubeUrlParser.parse("https://www.youtube.com/@GabrielPerez10/videos");
        assertEquals(YouTubeSourceMode.CHANNEL, handle.getMode());
        assertEquals(ChannelLookupType.HANDLE, handle.getChannelLookupType());
        assertEquals("@GabrielPerez10", handle.getChannelIdentifier());

        ParsedYouTubeSource channelId = YouTubeUrlParser.parse("https://www.youtube.com/channel/UC_x5XG1OV2P6uZZ5FSM9Ttw");
        assertEquals(YouTubeSourceMode.CHANNEL, channelId.getMode());
        assertEquals(ChannelLookupType.CHANNEL_ID, channelId.getChannelLookupType());
        assertEquals("UC_x5XG1OV2P6uZZ5FSM9Ttw", channelId.getChannelIdentifier());

        ParsedYouTubeSource custom = YouTubeUrlParser.parse("https://www.youtube.com/c/TalentusScout");
        assertEquals(YouTubeSourceMode.CHANNEL, custom.getMode());
        assertEquals(ChannelLookupType.CUSTOM, custom.getChannelLookupType());
        assertEquals("TalentusScout", custom.getChannelIdentifier());

        ParsedYouTubeSource user = YouTubeUrlParser.parse("https://www.youtube.com/user/VinotintoSub17");
        assertEquals(YouTubeSourceMode.CHANNEL, user.getMode());
        assertEquals(ChannelLookupType.USERNAME, user.getChannelLookupType());
        assertEquals("VinotintoSub17", user.getChannelIdentifier());
    }

    @Test
    void parse_InvalidOrMaliciousUrls_ThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> YouTubeUrlParser.parse(null));
        assertThrows(IllegalArgumentException.class, () -> YouTubeUrlParser.parse("http://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        assertThrows(IllegalArgumentException.class, () -> YouTubeUrlParser.parse("https://evil.com/watch?v=dQw4w9WgXcQ"));
        assertThrows(IllegalArgumentException.class, () -> YouTubeUrlParser.parse("https://www.youtube.com/watch?v=short"));
        assertThrows(IllegalArgumentException.class, () -> YouTubeUrlParser.parse("https://youtu.be/<script>123"));
        assertThrows(IllegalArgumentException.class, () -> YouTubeUrlParser.parse("https://www.youtube.com/"));
    }
}
