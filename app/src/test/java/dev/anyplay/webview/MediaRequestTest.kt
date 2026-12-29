package dev.anyplay.webview.player

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MediaRequestTest {
    @Test fun cacheRangeProjection() {
        val stats = StreamStats(cacheSnapshot("\"cache:362688;-0.023:2;5:9;NaN:10\""))
        assertEquals(362688, stats.report().getInt("cache_bytes"))
        assertEquals(listOf(BufferSpan(0f,.2f), BufferSpan(.5f,.9f)), stats.spans(0.0,10.0,null))
        assertTrue(StreamStats(cacheSnapshot(null)).spans(0.0,10.0,null).isEmpty())
    }
    @Test fun adaptiveEpisodeGridAndArtwork() {
        assertEquals(5, episodeColumns(342,64,1f))
        assertEquals(3, episodeColumns(342,64,1.5f))
        val body = JSONObject("""{"episodes":["1","2"],"episodes_index":0,"episodes_artwork":["https://example.org/a.jpg","http://localhost/a"]}""")
        assertEquals(listOf("https://example.org/a.jpg",""), MediaRequest.readMenu(body,"episodes",101).artwork)
    }
    @Test fun metadataAndLegacyChoices() {
        val body = JSONObject("""{"url":"https://example.org/v","episodes":["1","2"],
            "episodes_index":1,"episodes_details":["Watched",""],"mirrors":["A","B"],"mirrors_index":0}""")
        val request = MediaRequest.parse(body)
        assertEquals("Direct", request.transport)
        assertEquals("Watched", request.episodes.details.first())
        assertEquals("mirror", request.mirrorAction)
        assertTrue(request.mirrors.accepts(1))
        body.put("qualities", body.remove("mirrors")).put("qualities_index", 0)
        assertEquals("quality", MediaRequest.parse(body).mirrorAction)
    }

    @Test fun nativeRangesAndTiming() {
        val stats = StreamStats(JSONObject("""{"ranges":[[0,10],[35,50]],"cache_bytes":2300000,"sub_delay":-1.2}"""))
        assertEquals(listOf(BufferSpan(0f,.1f), BufferSpan(.35f,.5f)), stats.spans(35.0,100.0,4.0))
        assertEquals(listOf(BufferSpan(.35f,.39f)), StreamStats().spans(35.0,100.0,4.0))
        assertEquals(-1.2, stats.report().getDouble("sub_delay"), .001)
    }

    @Test fun originAndTitles() {
        val body = JSONObject("""{"episodes":["EP 1"],"episodes_index":0,"episodes_titles":["Arrival"],
            "origin":"https://example.org"}""")
        assertEquals("Arrival", MediaRequest.parse(body).episodes.titles.single())
        assertTrue(runCatching { MediaRequest.parse(body.put("origin","https://example.org/path")) }.isFailure)
        assertTrue(runCatching { MediaRequest.parse(body.put("origin","https://a,Authorization: x")) }.isFailure)
    }

    @Test fun timelineBounds() {
        assertEquals(BufferSpan(.25f,1f), bufferSpan(25.0,130.0,100.0))
        assertNull(bufferSpan(Double.NaN,3.0,5.0))
        assertNull(bufferSpan(1.0,3.0,0.0))
        assertNull(bufferSpan(3.0,1.0,5.0))
    }

    @Test fun selectionsAndTracks() {
        val body = JSONObject("""{"episodes":["1","2"],"episodes_index":0,
            "tracks":[{"kind":"audio","url":"https://example.org/a","default":true},
                      {"kind":"sub","url":"https://example.org/s","lang":"eng"}]}""")
        val request = MediaRequest.parse(body)
        assertTrue(request.episodes.accepts(1))
        assertFalse(request.episodes.accepts(0))
        assertFalse(request.episodes.accepts(2))
        assertEquals("select", request.tracks.first().command()[2])
        assertEquals("sub-add", request.tracks.last().command()[0])
        assertTrue(MediaRequest.parse(body,true).episodes.labels.isEmpty())
        assertTrue(runCatching { MediaRequest.parse(body.put("episodes_index",-1)) }.isFailure)
    }

    @Test fun blockUnsafeTracksAndHeaders() {
        val body = JSONObject("""{"tracks":[{"kind":"sub","url":"http://127.0.0.1:8000/sub"}]}""")
        assertTrue(runCatching { MediaRequest.parse(body,true) }.isFailure)
        assertTrue(runCatching { MediaRequest.parse(body.put("agent","a\nb")) }.isFailure)
    }
}
