--liquibase formatted sql

--changeset railway:dispatch-003
-- dispatch's local, lockable record of each line's state, fed by line-service's events. Booking and closure both
-- lock the line's row, which serializes them and closes the "line closed between check and booking" race.
create table line_states
(
    line_code  varchar(16)                 not null primary key,
    state      varchar(16)                 not null check (state in ('OPEN', 'MAINTENANCE', 'CLOSED')),
    -- time of the event that set this state; an older (redelivered) event never overwrites a newer state
    changed_at timestamp(6) with time zone not null
);
--rollback drop table line_states;
