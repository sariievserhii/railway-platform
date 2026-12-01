package com.railway.support.outbox;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;

/**
 * Carries the trace across the outbox: captures the W3C headers (traceparent, ...) when the event is written,
 * and continues that trace when the relay sends it later on a background thread. Without this, every trace would
 * end at the outbox table instead of continuing into the consuming service.
 * <p>
 * Tracing is optional: with no tracer (e.g. tracing disabled) both operations are no-ops.
 */
public class TraceContextCarrier {

    private final Tracer tracer;
    private final Propagator propagator;

    public TraceContextCarrier(Tracer tracer, Propagator propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /** No tracing (e.g. in tests that don't care about traces). */
    public static TraceContextCarrier none() {
        return new TraceContextCarrier(null, null);
    }

    /** @return the propagation headers of the current trace, or empty when there is none */
    Map<String, String> capture() {
        Map<String, String> headers = new HashMap<>();
        if (tracer != null && propagator != null) {
            TraceContext current = tracer.currentTraceContext().context();
            if (current != null) {
                // writes into our own map; the carrier argument the propagator passes back is declared @Nullable
                propagator.inject(current, headers, (carrier, key, value) -> headers.put(key, value));
            }
        }
        return headers;
    }

    /** Runs {@code work} inside a span that continues the captured trace (or plainly, if there is none). */
    <T> T continueTrace(Map<String, String> headers, String spanName, Supplier<T> work) {
        if (tracer == null || propagator == null || headers.isEmpty()) {
            return work.get();
        }
        Span span = propagator.extract(headers, Map::get).name(spanName).start();
        try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
            return work.get();
        } catch (RuntimeException e) {
            span.error(e);
            throw e;
        } finally {
            span.end();
        }
    }
}
