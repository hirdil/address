ALTER TABLE addresses DROP CONSTRAINT addresses_zip_check,
                      DROP CONSTRAINT addresses_kind_check,
                      ALTER COLUMN zip TYPE varchar(20);

UPDATE addresses SET kind = CASE kind
    WHEN 'Állandó' THEN 'Permanent'
    WHEN 'Ideiglenes' THEN 'Temporary'
    ELSE kind END;

ALTER TABLE addresses ADD CONSTRAINT addresses_zip_check
    CHECK (zip ~ '^[A-Za-z0-9][A-Za-z0-9 -]{0,19}$'),
    ADD CONSTRAINT addresses_kind_check CHECK (kind IN ('Permanent','Temporary'));
