--liquibase formatted sql

-- Demo data: the Una railway (Unska pruga), Novi Grad - Bihać - Martin Brod - Knin, all of its stations and stops.
-- Line kilometres: de.wikipedia "Bahnstrecke Novi Grad–Knin". Coordinates: OpenStreetMap; stops it doesn't map are
-- placed by line kilometre between their mapped neighbours ("position estimated"). Platforms: 2 for stations,
-- 1 for stops (approximation).
-- South of Martin Brod the line has been closed since 17 May 2010 (landslide damage): the stations served only by
-- that section are inactive. Martin Brod (end of the operable part) and Knin (also on L5) stay active.
-- Novi Grad and Knin exist already (changesets station-004 and station-003).

--changeset railway:station-005 context:demo
insert into stations (code, name, city, platforms, latitude, longitude, active) values
    ('RUDICE', 'Rudice',                 'Rudice',                 2, 44.9995, 16.3452, true ),
    ('RAKANI', 'Rakani',                 'Rakani',                 1, 44.9972, 16.3143, true ),
    ('BLATNA', 'Blatna',                 'Blatna',                 2, 44.9819, 16.2453, true ),
    ('BOSANSKA-OTOKA', 'Bosanska Otoka',         'Bosanska Otoka',         2, 44.9583, 16.1840, true ),
    ('DRENOVA-GLAVICA', 'Drenova Glavica',        'Drenova Glavica',        1, 44.9224, 16.1543, true ),
    ('PODVRAN', 'Podvran',                'Podvran',                1, 44.9094, 16.1564, true ),
    ('BOSANSKA-KRUPA', 'Bosanska Krupa',         'Bosanska Krupa',         2, 44.8862, 16.1494, true ),
    ('GRMUSA', 'Grmuša',                 'Grmuša',                 2, 44.9016, 16.0331, true ),
    ('CAZIN-SRBLJANI', 'Cazin-Srbljani',         'Cazin-Srbljani',         2, 44.8945, 15.9326, true ),
    ('BIHAC', 'Bihać',                  'Bihać',                  2, 44.8186, 15.8868, true ),
    ('PRITOKA', 'Pritoka',                'Pritoka',                1, 44.7922, 15.9014, true ),   -- position estimated
    ('RIPAC', 'Ripač',                  'Ripač',                  2, 44.7671, 15.9153, true ),   -- position estimated
    ('RACIC', 'Račić',                  'Račić',                  1, 44.7405, 15.9300, true ),   -- position estimated
    ('LOSKUN', 'Loskun',                 'Loskun',                 2, 44.6976, 15.9537, true ),
    ('STRBACKI-BUK', 'Štrbački Buk',           'Štrbački Buk',           1, 44.6592, 16.0101, true ),   -- position estimated
    ('KESTENOVAC', 'Kestenovac',             'Kestenovac',             2, 44.6391, 16.0396, true ),
    ('BUSEVIC', 'Bušević',                'Bušević',                1, 44.6009, 16.0611, true ),   -- position estimated
    ('KULEN-VAKUF', 'Kulen Vakuf',            'Kulen Vakuf',            2, 44.5604, 16.0839, true ),
    ('PALUCCI', 'Palučci',                'Palučci',                1, 44.5316, 16.1045, true ),   -- position estimated
    ('MARTIN-BROD', 'Martin Brod',            'Martin Brod',            2, 44.4892, 16.1348, true ),
    ('UNA', 'Una',                    'Una',                    2, 44.4255, 16.1440, false),
    ('BEGLUCI', 'Begluci',                'Begluci',                1, 44.4091, 16.1499, false),   -- position estimated
    ('BOSANSKI-OSREDCI-SRB', 'Bosanski Osredci-Srb',   'Bosanski Osredci-Srb',   2, 44.3765, 16.1616, false),   -- position estimated
    ('OSREDCI', 'Osredci',                'Osredci',                1, 44.3574, 16.1684, false),   -- position estimated
    ('LICKO-DUGO-POLJE', 'Ličko Dugo Polje',       'Ličko Dugo Polje',       2, 44.3270, 16.1793, false),   -- position estimated
    ('LICKA-KALDRMA', 'Lička Kaldrma',          'Lička Kaldrma',          2, 44.3005, 16.1888, false),   -- position estimated
    ('LICKI-TISKOVAC', 'Lički Tiškovac',         'Lički Tiškovac',         1, 44.2760, 16.1976, false),   -- position estimated
    ('BOSANSKI-DRENOVAC', 'Bosanski Drenovac',      'Bosanski Drenovac',      1, 44.2232, 16.2166, false),
    ('STRMICA', 'Strmica',                'Strmica',                2, 44.1721, 16.2573, false),
    ('KOMALIC', 'Komalić',                'Komalić',                1, 44.1400, 16.2434, false),   -- position estimated
    ('GOLUBIC', 'Golubić',                'Golubić',                2, 44.1081, 16.2295, false);   -- position estimated
--rollback delete from stations where code in ('RUDICE','RAKANI','BLATNA','BOSANSKA-OTOKA','DRENOVA-GLAVICA','PODVRAN','BOSANSKA-KRUPA','GRMUSA','CAZIN-SRBLJANI','BIHAC','PRITOKA','RIPAC','RACIC','LOSKUN','STRBACKI-BUK','KESTENOVAC','BUSEVIC','KULEN-VAKUF','PALUCCI','MARTIN-BROD','UNA','BEGLUCI','BOSANSKI-OSREDCI-SRB','OSREDCI','LICKO-DUGO-POLJE','LICKA-KALDRMA','LICKI-TISKOVAC','BOSANSKI-DRENOVAC','STRMICA','KOMALIC','GOLUBIC');
