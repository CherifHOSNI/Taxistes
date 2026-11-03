-- New problem: luggage (refused, or carrying it charged). New praise: help with luggage, free ride, help or access
-- for a person with reduced mobility (PMR). All three kinds of vehicle. (Driver profiles of plan §9.13 move to V13.)

INSERT INTO incident_type (code, severity, sort_order, polarity, vehicle_kinds) VALUES
    ('LUGGAGE_REFUSED',        2,  38, 'NEGATIVE', '{TAXI,COLLECTIVE,LOUAGE}'),
    ('LUGGAGE_HELP',           1, 160, 'POSITIVE', '{TAXI,COLLECTIVE,LOUAGE}'),
    ('FREE_RIDE',              1, 170, 'POSITIVE', '{TAXI,COLLECTIVE,LOUAGE}'),
    ('REDUCED_MOBILITY_HELP',  1, 180, 'POSITIVE', '{TAXI,COLLECTIVE,LOUAGE}');

INSERT INTO incident_type_i18n (type_code, locale, label, description) VALUES
    ('LUGGAGE_REFUSED',       'en', 'Luggage refused or charged',  'Refused to carry the luggage, or charged for carrying it.'),
    ('LUGGAGE_HELP',          'en', 'Helped with the luggage',     'Carried the luggage or helped load it.'),
    ('FREE_RIDE',             'en', 'Free ride',                   'The driver did not take any money for the ride.'),
    ('REDUCED_MOBILITY_HELP', 'en', 'Reduced mobility access',     'Adapted vehicle, or the driver helped a person with reduced mobility (wheelchair, walker, crutches).'),
    ('LUGGAGE_REFUSED',       'fr', 'Bagages refusés ou facturés', 'A refusé de porter les bagages, ou a fait payer leur port.'),
    ('LUGGAGE_HELP',          'fr', 'Aide pour les bagages',       'A porté les bagages ou aidé à les charger.'),
    ('FREE_RIDE',             'fr', 'Course gratuite',             'Le chauffeur n''a rien fait payer pour la course.'),
    ('REDUCED_MOBILITY_HELP', 'fr', 'Accès PMR',                   'Véhicule adapté, ou chauffeur qui a aidé une personne à mobilité réduite (fauteuil, déambulateur, béquilles).'),
    ('LUGGAGE_REFUSED',       'ar-TN', 'رفض يهزّ الدبش ولا خلّصنا عليه', 'ما حبّش يهزّ الدبش، ولا طلب فلوس باش يهزّو.'),
    ('LUGGAGE_HELP',          'ar-TN', 'عاونّا في الدبش',               'هزّ الدبش ولا عاون باش نحطّوه في الكرهبة.'),
    ('FREE_RIDE',             'ar-TN', 'الكورسة بلاش',                  'الشيفور ما خذاش فلوس على الكورسة.'),
    ('REDUCED_MOBILITY_HELP', 'ar-TN', 'مناسب لذوي الإعاقة',            'كرهبة مهيّأة، ولا الشيفور عاون شخص عندو صعوبة في الحركة (كرسي متحرّك، عكّاز).');
