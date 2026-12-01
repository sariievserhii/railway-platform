--liquibase formatted sql

-- Demo data: main-line stations of former Yugoslavia (Slovenia, Croatia, Bosnia and Herzegovina, Serbia,
-- Montenegro, North Macedonia) and Greece. Station names as written locally (Latin script), cities in English.
-- Coordinates and platform counts are realistic approximations, not official data.

--changeset railway:station-003 context:demo
insert into stations (code, name, city, platforms, latitude, longitude) values
    -- Slovenia
    ('LJUBLJANA',      'Ljubljana',               'Ljubljana',       8, 46.0581, 14.5108),
    ('ZIDANI-MOST',    'Zidani Most',             'Zidani Most',     4, 46.0839, 15.1683),
    -- Croatia
    ('ZAGREB-GK',      'Zagreb Glavni kolodvor',  'Zagreb',          9, 45.8044, 15.9786),
    ('SLAVONSKI-BROD', 'Slavonski Brod',          'Slavonski Brod',  5, 45.1607, 18.0153),
    ('VINKOVCI',       'Vinkovci',                'Vinkovci',        7, 45.2850, 18.8040),
    ('KARLOVAC',       'Karlovac',                'Karlovac',        4, 45.4930, 15.5560),
    ('OGULIN',         'Ogulin',                  'Ogulin',          4, 45.2640, 15.2240),
    ('GOSPIC',         'Gospić',                  'Gospić',          3, 44.5470, 15.3760),
    ('KNIN',           'Knin',                    'Knin',            5, 44.0400, 16.1990),
    ('SPLIT',          'Split',                   'Split',           6, 43.5040, 16.4400),
    ('PLOCE',          'Ploče',                   'Ploče',           4, 43.0560, 17.4370),
    -- Bosnia and Herzegovina
    ('SARAJEVO',       'Sarajevo',                'Sarajevo',        7, 43.8590, 18.3990),
    ('KONJIC',         'Konjic',                  'Konjic',          3, 43.6530, 17.9610),
    ('MOSTAR',         'Mostar',                  'Mostar',          4, 43.3480, 17.8130),
    ('CAPLJINA',       'Čapljina',                'Čapljina',        3, 43.1220, 17.7050),
    -- Serbia
    ('BEOGRAD-CENTAR', 'Beograd Centar',          'Belgrade',       10, 44.7943, 20.4417),
    ('NIS',            'Niš',                     'Niš',             7, 43.3210, 21.8890),
    ('VRANJE',         'Vranje',                  'Vranje',          3, 42.5530, 21.8970),
    ('VALJEVO',        'Valjevo',                 'Valjevo',         4, 44.2730, 19.8870),
    ('UZICE',          'Užice',                   'Užice',           3, 43.8580, 19.8410),
    ('PRIJEPOLJE',     'Prijepolje',              'Prijepolje',      3, 43.3920, 19.6480),
    -- Montenegro
    ('BIJELO-POLJE',   'Bijelo Polje',            'Bijelo Polje',    3, 43.0370, 19.7450),
    ('PODGORICA',      'Podgorica',               'Podgorica',       5, 42.4330, 19.2720),
    ('BAR',            'Bar',                     'Bar',             5, 42.0950, 19.1100),
    -- North Macedonia
    ('SKOPJE',         'Skopje',                  'Skopje',          8, 41.9900, 21.4460),
    ('VELES',          'Veles',                   'Veles',           4, 41.7150, 21.7750),
    ('GEVGELIJA',      'Gevgelija',               'Gevgelija',       6, 41.1420, 22.5010),
    -- Greece
    ('THESSALONIKI',   'Thessaloniki',            'Thessaloniki',   12, 40.6440, 22.9300),
    ('LARISSA',        'Larisa',                  'Larissa',         6, 39.6460, 22.4140),
    ('LIANOKLADI',     'Lianokladi',              'Lamia',           4, 38.8920, 22.3170),
    ('THIVA',          'Thiva',                   'Thebes',          4, 38.3190, 23.3170),
    ('ATHINA',         'Athina (Larissis)',       'Athens',         10, 37.9920, 23.7210),
    ('SERRES',         'Serres',                  'Serres',          4, 41.0750, 23.5530),
    ('DRAMA',          'Drama',                   'Drama',           4, 41.1460, 24.1430),
    ('XANTHI',         'Xanthi',                  'Xanthi',          3, 41.1310, 24.8880),
    ('KOMOTINI',       'Komotini',                'Komotini',        3, 41.1190, 25.4050),
    ('ALEXANDROUPOLI', 'Alexandroupoli',          'Alexandroupoli',  4, 40.8470, 25.8740);
--rollback delete from stations where code in ('LJUBLJANA','ZIDANI-MOST','ZAGREB-GK','SLAVONSKI-BROD','VINKOVCI','KARLOVAC','OGULIN','GOSPIC','KNIN','SPLIT','PLOCE','SARAJEVO','KONJIC','MOSTAR','CAPLJINA','BEOGRAD-CENTAR','NIS','VRANJE','VALJEVO','UZICE','PRIJEPOLJE','BIJELO-POLJE','PODGORICA','BAR','SKOPJE','VELES','GEVGELIJA','THESSALONIKI','LARISSA','LIANOKLADI','THIVA','ATHINA','SERRES','DRAMA','XANTHI','KOMOTINI','ALEXANDROUPOLI');
