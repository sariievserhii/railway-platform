--liquibase formatted sql

--changeset railway:dispatch-002 context:demo
insert into trains (number, type, capacity, status) values
    ('IC-743', 'INTERCITY', 580, 'AVAILABLE'),
    ('IC-91',  'INTERCITY', 600, 'AVAILABLE'),
    ('R-6401', 'REGIONAL',  320, 'AVAILABLE'),
    ('F-2001', 'FREIGHT',     0, 'AVAILABLE');
--rollback delete from trains;
