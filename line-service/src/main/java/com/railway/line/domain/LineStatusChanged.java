package com.railway.line.domain;

/**
 * Domain event: a line's operational status changed. Raised by the service layer; how (and whether) it leaves
 * the service is the messaging adapter's decision.
 */
public record LineStatusChanged(String lineCode, String lineName, LineStatus oldStatus, LineStatus newStatus,
                                String reason) {
}
