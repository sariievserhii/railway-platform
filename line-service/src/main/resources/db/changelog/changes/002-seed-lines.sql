--liquibase formatted sql

--changeset railway:line-002 context:demo
insert into railway_lines (code, name, max_speed_kmh, electrified, status, stations_verified) values
    ('L1', 'Kyiv - Lviv',    160, true, 'OPEN', true),
    ('L2', 'Kyiv - Odesa',   140, true, 'OPEN', true),
    ('L3', 'Kyiv - Kharkiv', 160, true, 'OPEN', true);

insert into line_stops (line_id, stop_order, station_code, distance_km)
select l.id, s.stop_order, s.station_code, s.distance_km
from railway_lines l
join (values
    ('L1', 1, 'KYIV-PAS', 0), ('L1', 2, 'VINNYTSIA', 260), ('L1', 3, 'KHMELNYTSKYI', 380),
    ('L1', 4, 'TERNOPIL', 495), ('L1', 5, 'LVIV', 620),
    ('L2', 1, 'KYIV-PAS', 0), ('L2', 2, 'VINNYTSIA', 260), ('L2', 3, 'ODESA-HOL', 660),
    ('L3', 1, 'KYIV-PAS', 0), ('L3', 2, 'POLTAVA-KYI', 340), ('L3', 3, 'KHARKIV-PAS', 490)
) as s(line_code, stop_order, station_code, distance_km) on s.line_code = l.code;
--rollback delete from line_stops; delete from railway_lines;
