-- Good taxis can be reported too: an incident type is NEGATIVE (a problem) or POSITIVE (praise).
-- Positive types never reach the incident map; they count in a taxi's summary and in the ranking.
-- (The driver profiles of plan §9.13 move to V9.)
ALTER TABLE incident_type
    ADD COLUMN polarity varchar(8) NOT NULL DEFAULT 'NEGATIVE',
    ADD CONSTRAINT chk_incident_type_polarity CHECK (polarity IN ('NEGATIVE', 'POSITIVE'));

-- severity only means something for problems: positive types keep the minimum
INSERT INTO incident_type (code, severity, sort_order, polarity) VALUES
    ('ACCIDENT',       5,  65, 'NEGATIVE'),
    ('GOOD_DRIVING',   1, 110, 'POSITIVE'),
    ('FAIR_FARE',      1, 120, 'POSITIVE'),
    ('COURTEOUS',      1, 130, 'POSITIVE'),
    ('CLEAN_TAXI',     1, 140, 'POSITIVE'),
    ('HELPFUL',        1, 150, 'POSITIVE');

INSERT INTO incident_type_i18n (type_code, locale, label, description) VALUES
    -- English
    ('ACCIDENT',     'en', 'Accident',               'The taxi was involved in a road accident.'),
    ('GOOD_DRIVING', 'en', 'Good driving',           'Calm, careful driving that respects the highway code.'),
    ('FAIR_FARE',    'en', 'Fair fare',              'Meter on, and the price matched the fare.'),
    ('COURTEOUS',    'en', 'Courteous driver',       'Polite and respectful throughout the ride.'),
    ('CLEAN_TAXI',   'en', 'Clean taxi',             'A clean, well-kept vehicle.'),
    ('HELPFUL',      'en', 'Helpful driver',         'Helped with luggage, took the best route, waited when asked.'),
    -- French
    ('ACCIDENT',     'fr', 'Accident',               'Le taxi a été impliqué dans un accident de la route.'),
    ('GOOD_DRIVING', 'fr', 'Bonne conduite',         'Conduite calme et prudente, respect du code de la route.'),
    ('FAIR_FARE',    'fr', 'Tarif conforme',         'Compteur allumé et prix conforme au tarif.'),
    ('COURTEOUS',    'fr', 'Chauffeur courtois',     'Poli et respectueux pendant toute la course.'),
    ('CLEAN_TAXI',   'fr', 'Taxi propre',            'Véhicule propre et bien entretenu.'),
    ('HELPFUL',      'fr', 'Chauffeur serviable',    'Aide avec les bagages, meilleur itinéraire, a attendu si besoin.'),
    -- Tunisian dialect (Arabic script)
    ('ACCIDENT',     'ar-TN', 'كسيدة',                'التاكسي صارتلو كسيدة في الطريق.'),
    ('GOOD_DRIVING', 'ar-TN', 'سياقة باهية',          'يسوق بالهداوة وبالعقل ويحترم قانون الطرقات.'),
    ('FAIR_FARE',    'ar-TN', 'السوم مضبوط',          'الكونتور شاعل والسوم كيف التعريفة.'),
    ('COURTEOUS',    'ar-TN', 'سوّاق متربّي',         'محترم ولطيف طول الكورسة.'),
    ('CLEAN_TAXI',   'ar-TN', 'تاكسي نظيف',           'الكرهبة نظيفة ومعتنى بيها.'),
    ('HELPFUL',      'ar-TN', 'سوّاق يعاون',          'عاون في الدبش، هزّ أقرب ثنية، استنّى كي لزم.');
