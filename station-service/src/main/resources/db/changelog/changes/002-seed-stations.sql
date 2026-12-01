--liquibase formatted sql

--changeset railway:station-002 context:demo
insert into stations (code, name, city, platforms, latitude, longitude) values
    ('KYIV-PAS',     'Kyiv-Pasazhyrskyi',    'Kyiv',         15, 50.4405, 30.4890),
    ('VINNYTSIA',    'Vinnytsia',            'Vinnytsia',     6, 49.2296, 28.4498),
    ('KHMELNYTSKYI', 'Khmelnytskyi',         'Khmelnytskyi',  5, 49.4190, 26.9790),
    ('TERNOPIL',     'Ternopil',             'Ternopil',      5, 49.5494, 25.5924),
    ('LVIV',         'Lviv',                 'Lviv',          8, 49.8396, 23.9945),
    ('ODESA-HOL',    'Odesa-Holovna',        'Odesa',         8, 46.4682, 30.7417),
    ('POLTAVA-KYI',  'Poltava-Kyivska',      'Poltava',       5, 49.5976, 34.5196),
    ('KHARKIV-PAS',  'Kharkiv-Pasazhyrskyi', 'Kharkiv',      12, 49.9897, 36.2059),
    ('DNIPRO-HOL',   'Dnipro-Holovnyi',      'Dnipro',       10, 48.4775, 35.0156);
--rollback delete from stations;
