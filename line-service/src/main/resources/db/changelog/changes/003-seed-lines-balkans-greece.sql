--liquibase formatted sql

-- Demo data: main lines of former Yugoslavia and Greece, including the cross-border links that join them
-- (Ljubljana - Zagreb - Belgrade, Belgrade - Skopje, Skopje - Thessaloniki). Station codes come from
-- station-service's changeset station-003. Distances are approximate rail kilometres, not timetable data.

--changeset railway:line-003 context:demo
insert into railway_lines (code, name, max_speed_kmh, electrified, status, stations_verified) values
    ('L4',  'Ljubljana - Zagreb - Belgrade',    120, true,  'OPEN', true),
    ('L5',  'Zagreb - Split (Lika railway)',    100, false, 'OPEN', true),
    ('L6',  'Belgrade - Nis - Skopje',          120, true,  'OPEN', true),
    ('L7',  'Belgrade - Bar',                   100, true,  'OPEN', true),
    ('L8',  'Sarajevo - Mostar - Ploce',        100, true,  'OPEN', true),
    ('L9',  'Skopje - Thessaloniki',            120, true,  'OPEN', true),
    ('L10', 'Thessaloniki - Athens',            200, true,  'OPEN', true),
    ('L11', 'Thessaloniki - Alexandroupoli',    120, false, 'OPEN', true);

insert into line_stops (line_id, stop_order, station_code, distance_km)
select l.id, s.stop_order, s.station_code, s.distance_km
from railway_lines l
join (values
    ('L4', 1, 'LJUBLJANA', 0),        ('L4', 2, 'ZIDANI-MOST', 64),     ('L4', 3, 'ZAGREB-GK', 141),
    ('L4', 4, 'SLAVONSKI-BROD', 337), ('L4', 5, 'VINKOVCI', 393),       ('L4', 6, 'BEOGRAD-CENTAR', 541),

    ('L5', 1, 'ZAGREB-GK', 0),        ('L5', 2, 'KARLOVAC', 53),        ('L5', 3, 'OGULIN', 109),
    ('L5', 4, 'GOSPIC', 213),         ('L5', 5, 'KNIN', 342),           ('L5', 6, 'SPLIT', 423),

    ('L6', 1, 'BEOGRAD-CENTAR', 0),   ('L6', 2, 'NIS', 244),            ('L6', 3, 'VRANJE', 355),
    ('L6', 4, 'SKOPJE', 465),

    ('L7', 1, 'BEOGRAD-CENTAR', 0),   ('L7', 2, 'VALJEVO', 77),         ('L7', 3, 'UZICE', 168),
    ('L7', 4, 'PRIJEPOLJE', 278),     ('L7', 5, 'BIJELO-POLJE', 318),   ('L7', 6, 'PODGORICA', 452),
    ('L7', 7, 'BAR', 476),

    ('L8', 1, 'SARAJEVO', 0),         ('L8', 2, 'KONJIC', 59),          ('L8', 3, 'MOSTAR', 131),
    ('L8', 4, 'CAPLJINA', 167),       ('L8', 5, 'PLOCE', 195),

    ('L9', 1, 'SKOPJE', 0),           ('L9', 2, 'VELES', 51),           ('L9', 3, 'GEVGELIJA', 167),
    ('L9', 4, 'THESSALONIKI', 246),

    ('L10', 1, 'THESSALONIKI', 0),    ('L10', 2, 'LARISSA', 147),       ('L10', 3, 'LIANOKLADI', 289),
    ('L10', 4, 'THIVA', 415),         ('L10', 5, 'ATHINA', 502),

    ('L11', 1, 'THESSALONIKI', 0),    ('L11', 2, 'SERRES', 117),        ('L11', 3, 'DRAMA', 193),
    ('L11', 4, 'XANTHI', 296),        ('L11', 5, 'KOMOTINI', 342),      ('L11', 6, 'ALEXANDROUPOLI', 443)
) as s(line_code, stop_order, station_code, distance_km) on s.line_code = l.code;
--rollback delete from railway_lines where code in ('L4','L5','L6','L7','L8','L9','L10','L11');
