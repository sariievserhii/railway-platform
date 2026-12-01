package com.railway.common.event;

public enum LineStatus {
    OPEN,
    MAINTENANCE,
    CLOSED;

    public boolean acceptsTraffic() {
        return this == OPEN;
    }
}
