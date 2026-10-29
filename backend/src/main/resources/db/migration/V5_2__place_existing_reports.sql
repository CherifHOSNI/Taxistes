-- Re-places reports filed before the gazetteer existed, with the new boundaries. Points only:
-- older AREA reports carried just a governorate, which V5 already copied to area_id.
UPDATE report r SET governorate_id = g.id
FROM admin_area g
WHERE r.location IS NOT NULL AND g.level = 'GOVERNORATE' AND ST_Contains(g.geom, r.location);

UPDATE report r SET delegation_id = d.id
FROM admin_area d
WHERE r.location IS NOT NULL AND d.level = 'DELEGATION' AND ST_Contains(d.geom, r.location);

UPDATE report r SET municipality_id = (
    SELECT m.id FROM admin_area m
    WHERE m.level = 'MUNICIPALITY' AND ST_Contains(m.geom, r.location)
    ORDER BY ST_Area(m.geom), m.code LIMIT 1)
WHERE r.location IS NOT NULL;

UPDATE report SET area_id = coalesce(municipality_id, delegation_id, governorate_id)
WHERE location IS NOT NULL;
