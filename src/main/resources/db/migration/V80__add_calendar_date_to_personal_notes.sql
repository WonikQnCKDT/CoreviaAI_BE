ALTER TABLE notes ADD COLUMN calendar_date DATE;

CREATE INDEX idx_notes_user_calendar_date ON notes (user_id, calendar_date);
