-- Project only the nested values unavailable via the Android scalar API.
-- One compact sample keeps the byte count and all ranges on the same tick.
local mp = require "mp"
local key = "user-data/anyplay-stats"
local function sample()
    local cache = mp.get_property_native("demuxer-cache-state") or {}
    local parts = { "cache:" .. tostring(cache["total-bytes"] or "-") }
    for i, r in ipairs(cache["seekable-ranges"] or {}) do
        if i > 32 then break end
        parts[#parts + 1] = string.format("%.6f:%.6f", r.start, r["end"])
    end
    mp.set_property(key, table.concat(parts, ";"))
end
local timer = mp.add_periodic_timer(0.5, sample)
timer:stop()
mp.register_event("file-loaded", function() sample(); timer:resume() end)
mp.register_event("end-file", function() timer:stop(); mp.set_property(key, "") end)
