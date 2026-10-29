-- Initial incident taxonomy. Enrich by adding rows (no code change needed).
INSERT INTO incident_type (code, severity, sort_order) VALUES
    ('REFUSED_TO_STOP',      2, 10),
    ('REFUSED_DESTINATION',  2, 20),
    ('METER_OFF_OVERCHARGE', 3, 30),
    ('VERBAL_ABUSE',         4, 40),
    ('HARASSMENT',           5, 50),
    ('DANGEROUS_DRIVING',    4, 60),
    ('SMOKING',              1, 70),
    ('OTHER',                2, 999);

INSERT INTO incident_type_i18n (type_code, locale, label, description) VALUES
    -- English
    ('REFUSED_TO_STOP',      'en', 'Refused to stop',           'The taxi was free but did not stop for you.'),
    ('REFUSED_DESTINATION',  'en', 'Refused the destination',   'The driver refused the ride once you said where you were going.'),
    ('METER_OFF_OVERCHARGE', 'en', 'Meter off / overcharging',  'No meter, meter tampered with, or a price above the fare.'),
    ('VERBAL_ABUSE',         'en', 'Verbal abuse',              'Insults, threats or aggressive language.'),
    ('HARASSMENT',           'en', 'Harassment',                'Sexual or other harassment, inappropriate behaviour.'),
    ('DANGEROUS_DRIVING',    'en', 'Dangerous driving',         'Speeding, phone at the wheel, reckless manoeuvres.'),
    ('SMOKING',              'en', 'Smoking in the taxi',       'The driver smoked during the ride.'),
    ('OTHER',                'en', 'Other',                     'Something else — please describe it.'),
    -- French
    ('REFUSED_TO_STOP',      'fr', 'Refus de s''arrêter',             'Le taxi était libre mais ne s''est pas arrêté.'),
    ('REFUSED_DESTINATION',  'fr', 'Refus de destination',            'Le chauffeur a refusé la course en apprenant la destination.'),
    ('METER_OFF_OVERCHARGE', 'fr', 'Compteur éteint / surfacturation', 'Pas de compteur, compteur trafiqué ou prix supérieur au tarif.'),
    ('VERBAL_ABUSE',         'fr', 'Insultes ou agressivité verbale', 'Insultes, menaces ou propos agressifs.'),
    ('HARASSMENT',           'fr', 'Harcèlement',                     'Harcèlement sexuel ou autre, comportement déplacé.'),
    ('DANGEROUS_DRIVING',    'fr', 'Conduite dangereuse',             'Excès de vitesse, téléphone au volant, manœuvres dangereuses.'),
    ('SMOKING',              'fr', 'Fume dans le taxi',               'Le chauffeur a fumé pendant la course.'),
    ('OTHER',                'fr', 'Autre',                           'Autre chose — merci de décrire.'),
    -- Tunisian dialect (Arabic script)
    ('REFUSED_TO_STOP',      'ar-TN', 'ما حبش يوقف',                    'التاكسي كان فاضي أما ما وقفش.'),
    ('REFUSED_DESTINATION',  'ar-TN', 'ما حبش يهزني للبلاصة',           'السوّاق رفض الكورسة كي عرف وين ماشي.'),
    ('METER_OFF_OVERCHARGE', 'ar-TN', 'الكونتور مطفي ولا زاد في السوم', 'ما فمّاش كونتور، ولا كونتور ملعوب بيه، ولا سوم أكثر من التعريفة.'),
    ('VERBAL_ABUSE',         'ar-TN', 'كلام خايب ولا تعدّي بالكلام',    'مسبّة، تهديد ولا كلام عدواني.'),
    ('HARASSMENT',           'ar-TN', 'تحرّش',                          'تحرّش جنسي ولا غيرو، تصرّف موش لايق.'),
    ('DANGEROUS_DRIVING',    'ar-TN', 'سياقة خطيرة',                    'سرعة زايدة، تلفون في اليد، مناورات خطيرة.'),
    ('SMOKING',              'ar-TN', 'يدخّن في التاكسي',               'السوّاق دخّن وقت الكورسة.'),
    ('OTHER',                'ar-TN', 'حاجة أخرى',                      'حاجة أخرى — وصّفها من فضلك.');
