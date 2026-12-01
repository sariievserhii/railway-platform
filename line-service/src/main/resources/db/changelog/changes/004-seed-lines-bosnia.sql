--liquibase formatted sql

-- Demo data: two lines of northern Bosnia and Herzegovina meeting at the Doboj junction.
--   L12 Sarajevo - Doboj - Banja Luka - Novi Grad (Corridor Vc, then towards the Una valley; electrified)
--   L13 Doboj - Tuzla - Zvornik - Ruma (into Serbia at Zvornik; diesel)
-- Station codes come from station-service's changesets station-003 / station-004.
-- Distances are approximate rail kilometres, not timetable data.

--changeset railway:line-004 context:demo
insert into railway_lines (code, name, max_speed_kmh, electrified, status, stations_verified) values
    ('L12', 'Sarajevo - Doboj - Banja Luka - Novi Grad', 100, true,  'OPEN', true),
    ('L13', 'Doboj - Tuzla - Zvornik - Ruma',             80, false, 'OPEN', true);

insert into line_stops (line_id, stop_order, station_code, distance_km)
select l.id, s.stop_order, s.station_code, s.distance_km
from railway_lines l
join (values
    ('L12', 1, 'SARAJEVO', 0),   ('L12', 2, 'DOBOJ', 152),    ('L12', 3, 'BANJA-LUKA', 244),
    ('L12', 4, 'NOVI-GRAD', 335),

    ('L13', 1, 'DOBOJ', 0),      ('L13', 2, 'TUZLA', 66),     ('L13', 3, 'ZVORNIK', 126),
    ('L13', 4, 'RUMA', 226)
) as s(line_code, stop_order, station_code, distance_km) on s.line_code = l.code;
--rollback delete from railway_lines where code in ('L12','L13');
