-- FR-11 learning status per note. Existing and new notes start as NEW; any change between the values is allowed.
ALTER TABLE note ADD COLUMN status varchar(10) NOT NULL DEFAULT 'NEW'
    CONSTRAINT note_status_check CHECK (status IN ('NEW', 'LEARNING', 'LEARNED'));
