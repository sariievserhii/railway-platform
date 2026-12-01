--liquibase formatted sql

-- Transactional outbox (com.railway.support.outbox). Shared by every service that publishes events:
-- include this file from the service's db.changelog-master.yaml.

--changeset railway:outbox-001
create table outbox_events
(
    id           bigint generated always as identity primary key,
    topic        varchar(255)                not null,
    message_key  varchar(255)                not null,  -- Kafka key: events with the same key stay in order
    payload      text                        not null,  -- the event as JSON, exactly as it will be published
    headers      text                        not null default '{}',  -- trace context (traceparent, ...) as JSON
    created_at   timestamp(6) with time zone not null,
    published_at timestamp(6) with time zone,           -- null = not yet acknowledged by Kafka
    attempts     integer                     not null default 0,
    last_error   varchar(1000)
);
-- the relay only ever reads unpublished rows, in id order
create index idx_outbox_pending on outbox_events (id) where published_at is null;
-- cleanup deletes published rows by age
create index idx_outbox_published_at on outbox_events (published_at) where published_at is not null;
--rollback drop table outbox_events;
