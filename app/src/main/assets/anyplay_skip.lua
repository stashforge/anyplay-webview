-- Only act on bounded chapter ranges supplied by Anyplay for the current file.
local mp = require "mp"
local utils = require "mp.utils"
local ranges, skipped = {}, {}
mp.register_event("start-file", function() ranges, skipped = {}, {} end)
mp.register_script_message("anyplay-ranges", function(json)
    ranges = utils.parse_json(json) or {}
end)
mp.add_periodic_timer(0.2, function()
    if #ranges == 0 or mp.get_property_bool("pause") or mp.get_property_bool("seeking") then return end
    local time = mp.get_property_number("time-pos")
    if not time then return end
    for _, range in ipairs(ranges) do
        local start, finish = range[1], range[2]
        if time >= start and time < finish and not skipped[start] then
            skipped[start] = true
            mp.commandv("seek", finish, "absolute+exact")
            mp.osd_message("Skipped " .. range[3], 1)
            return
        end
    end
end)
