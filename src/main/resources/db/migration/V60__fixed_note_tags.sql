CREATE TABLE note_tags (
    note_id BIGINT NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
    tag_code VARCHAR(30) NOT NULL,
    PRIMARY KEY (note_id, tag_code),
    CHECK (tag_code IN ('WORKLOG', 'MEETING', 'WEEKLY_REPORT'))
);

CREATE TABLE note_template_tags (
    template_id BIGINT NOT NULL REFERENCES note_templates(id) ON DELETE CASCADE,
    tag_code VARCHAR(30) NOT NULL,
    PRIMARY KEY (template_id, tag_code),
    CHECK (tag_code IN ('WORKLOG', 'MEETING', 'WEEKLY_REPORT'))
);

INSERT INTO note_template_tags (template_id, tag_code)
SELECT id, CASE kind WHEN 'WORKLOG' THEN 'WORKLOG' WHEN 'MEETING' THEN 'MEETING' WHEN 'WEEKLY_REPORT' THEN 'WEEKLY_REPORT' END
FROM note_templates WHERE scope = 'SYSTEM' AND kind IN ('WORKLOG', 'MEETING', 'WEEKLY_REPORT');
