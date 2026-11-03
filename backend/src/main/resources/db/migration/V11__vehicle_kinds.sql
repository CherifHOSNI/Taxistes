-- Louages and taxis collectifs, step 1 (Phase 12): every report says which kind of vehicle it was about, and a
-- vehicle's kind is the one most of its reports give. No routes or stations yet.
--   TAXI        taxi individuel (yellow, metered)
--   COLLECTIVE  taxi collectif (shared, fixed fare, within a region)
--   LOUAGE      louage (shared minibus between towns, leaves its station when full)
-- (The driver profiles of plan §9.13 move to V12.)

ALTER TABLE report
    ADD COLUMN vehicle_kind varchar(16) NOT NULL DEFAULT 'TAXI',
    ADD CONSTRAINT chk_report_vehicle_kind CHECK (vehicle_kind IN ('TAXI', 'COLLECTIVE', 'LOUAGE'));

ALTER TABLE taxi
    ADD COLUMN vehicle_kind varchar(16) NOT NULL DEFAULT 'TAXI',
    ADD CONSTRAINT chk_taxi_vehicle_kind CHECK (vehicle_kind IN ('TAXI', 'COLLECTIVE', 'LOUAGE'));

-- which vehicles a type applies to; the form only offers those
ALTER TABLE incident_type
    ADD COLUMN vehicle_kinds varchar(16)[] NOT NULL DEFAULT '{TAXI,COLLECTIVE,LOUAGE}',
    ADD CONSTRAINT chk_incident_type_vehicle_kinds
        CHECK (cardinality(vehicle_kinds) > 0 AND vehicle_kinds <@ '{TAXI,COLLECTIVE,LOUAGE}'::varchar(16)[]);

-- a louage leaves its station: nobody hails it in the street, and nobody refuses a destination on a fixed route
UPDATE incident_type SET vehicle_kinds = '{TAXI,COLLECTIVE}' WHERE code = 'REFUSED_TO_STOP';
UPDATE incident_type SET vehicle_kinds = '{TAXI}' WHERE code IN ('REFUSED_DESTINATION', 'METER_OFF_OVERCHARGE');

-- "fair fare" no longer speaks of the meter only
UPDATE incident_type_i18n SET description = 'The price matched the fare: meter on in a taxi, the official fare in a louage or a taxi collectif.'
    WHERE type_code = 'FAIR_FARE' AND locale = 'en';
UPDATE incident_type_i18n SET description = 'Prix conforme au tarif : compteur allumé en taxi, tarif officiel en louage ou en taxi collectif.'
    WHERE type_code = 'FAIR_FARE' AND locale = 'fr';
UPDATE incident_type_i18n SET description = 'السوم كيف التعريفة: الكونتور شاعل في التاكسي، والتعريفة الرسمية في اللواج ولا التاكسي الجماعي.'
    WHERE type_code = 'FAIR_FARE' AND locale = 'ar-TN';

INSERT INTO incident_type (code, severity, sort_order, polarity, vehicle_kinds) VALUES
    ('FARE_ABOVE_TARIFF',          3, 32, 'NEGATIVE', '{COLLECTIVE,LOUAGE}'),
    ('OVERLOADED',                 3, 34, 'NEGATIVE', '{COLLECTIVE,LOUAGE}'),
    ('DROPPED_BEFORE_DESTINATION', 3, 36, 'NEGATIVE', '{COLLECTIVE,LOUAGE}');

INSERT INTO incident_type_i18n (type_code, locale, label, description) VALUES
    ('FARE_ABOVE_TARIFF',          'en', 'Fare above the tariff',          'Asked for more than the official fare, or an extra for luggage or for the seat.'),
    ('OVERLOADED',                 'en', 'Too many passengers',            'More passengers on board than there are seats.'),
    ('DROPPED_BEFORE_DESTINATION', 'en', 'Dropped before the destination', 'Passengers had to get off before the end of the route that was paid for.'),
    ('FARE_ABOVE_TARIFF',          'fr', 'Prix au-dessus du tarif',        'Plus que le tarif officiel, ou un supplément pour les bagages ou la place.'),
    ('OVERLOADED',                 'fr', 'Passagers en surnombre',         'Plus de passagers à bord que de places.'),
    ('DROPPED_BEFORE_DESTINATION', 'fr', 'Déposé avant la destination',    'Les passagers ont dû descendre avant la fin du trajet payé.'),
    ('FARE_ABOVE_TARIFF',          'ar-TN', 'السوم فوق التعريفة',          'طلب أكثر من التعريفة الرسمية، ولا زيادة على الدبش ولا على البلاصة.'),
    ('OVERLOADED',                 'ar-TN', 'ركاب أكثر من البلايص',         'الركاب أكثر من عدد البلايص.'),
    ('DROPPED_BEFORE_DESTINATION', 'ar-TN', 'هبّطنا قبل ما نوصلو',         'الركاب لزمهم يهبطو قبل آخر الثنية اللي خلصوها.');

CREATE INDEX idx_report_taxi_kind ON report(taxi_id, vehicle_kind) WHERE taxi_id IS NOT NULL;
