--liquibase formatted sql

-- Demo data: the Una railway (Unska pruga) as two lines meeting at Martin Brod.
--   L14 Novi Grad - Bihać - Martin Brod: the part that can still be operated (max. 50 km/h)
--   L15 Martin Brod - Knin: CLOSED since 17 May 2010 (landslide damage, "0 km/h"). A closed line cannot be
--       used: dispatch-service refuses to schedule trips on it, so no train can be sent south of Martin Brod.
-- Line kilometres from de.wikipedia "Bahnstrecke Novi Grad–Knin"; Pritoka and Komalić have no published position
-- and are placed midway between their neighbours.

--changeset railway:line-005 context:demo
insert into railway_lines (code, name, max_speed_kmh, electrified, status, stations_verified) values
    ('L14', 'Novi Grad - Bihać - Martin Brod (Una railway)', 50, false, 'OPEN',   true),
    ('L15', 'Martin Brod - Knin (Una railway)',              50, false, 'CLOSED', true);

insert into line_stops (line_id, stop_order, station_code, distance_km)
select l.id, s.stop_order, s.station_code, s.distance_km
from railway_lines l
join (values
    ('L14', 1, 'NOVI-GRAD', 0),
    ('L14', 2, 'RUDICE', 9),
    ('L14', 3, 'RAKANI', 13),
    ('L14', 4, 'BLATNA', 17),
    ('L14', 5, 'BOSANSKA-OTOKA', 24),
    ('L14', 6, 'DRENOVA-GLAVICA', 28),
    ('L14', 7, 'PODVRAN', 30),
    ('L14', 8, 'BOSANSKA-KRUPA', 34),
    ('L14', 9, 'GRMUSA', 46),
    ('L14', 10, 'CAZIN-SRBLJANI', 55),
    ('L14', 11, 'BIHAC', 66),
    ('L14', 12, 'PRITOKA', 70),
    ('L14', 13, 'RIPAC', 74),
    ('L14', 14, 'RACIC', 78),
    ('L14', 15, 'LOSKUN', 85),
    ('L14', 16, 'STRBACKI-BUK', 92),
    ('L14', 17, 'KESTENOVAC', 95),
    ('L14', 18, 'BUSEVIC', 100),
    ('L14', 19, 'KULEN-VAKUF', 105),
    ('L14', 20, 'PALUCCI', 110),
    ('L14', 21, 'MARTIN-BROD', 116),
    ('L15', 1, 'MARTIN-BROD', 0),
    ('L15', 2, 'UNA', 8),
    ('L15', 3, 'BEGLUCI', 10),
    ('L15', 4, 'BOSANSKI-OSREDCI-SRB', 15),
    ('L15', 5, 'OSREDCI', 18),
    ('L15', 6, 'LICKO-DUGO-POLJE', 23),
    ('L15', 7, 'LICKA-KALDRMA', 27),
    ('L15', 8, 'LICKI-TISKOVAC', 30),
    ('L15', 9, 'BOSANSKI-DRENOVAC', 38),
    ('L15', 10, 'STRMICA', 45),
    ('L15', 11, 'KOMALIC', 49),
    ('L15', 12, 'GOLUBIC', 53),
    ('L15', 13, 'KNIN', 62)
) as s(line_code, stop_order, station_code, distance_km) on s.line_code = l.code;
--rollback delete from railway_lines where code in ('L14','L15');
