package com.railway.dispatch.service.port;

import java.util.List;

import com.railway.dispatch.domain.LineState;

/** The parts of a line that dispatch cares about: is it usable, and which stations does it run through, in order. */
public record LineInfo(String code, LineState state, List<String> stationCodes) {

    public LineInfo {
        stationCodes = List.copyOf(stationCodes);
    }

    public boolean acceptsTraffic() {
        return state.acceptsTraffic();
    }

    /** Station codes in travel direction. */
    public List<String> route(boolean reverse) {
        return reverse ? stationCodes.reversed() : stationCodes;
    }
}
