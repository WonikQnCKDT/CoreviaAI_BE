package org.wonik.coreviaai_be.domain.management.report.notes;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;
import org.wonik.coreviaai_be.domain.feature.note.crypto.NoteContentConverter;
import org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.Kind;

@Entity
@Table(name="project_note_reports")
class ReportArchive {
    @Id UUID id;
    long projectId;
    long authorId;
    @Enumerated(EnumType.STRING) @Column(length=20) Kind kind;
    @Column(length=200) String title;
    @Convert(converter=NoteContentConverter.class) @Column(columnDefinition="text") String body;
    @Convert(converter=NoteContentConverter.class) @Column(columnDefinition="text") String metrics;
    LocalDate periodStart;
    LocalDate periodEnd;
    Instant createdAt;
    Instant publishedAt;
    boolean usedPersonal;
    boolean ranked;
    /** 처음 저장할 때 AI 초안 본문을 고쳤는지(NFR-11 수정률) */
    boolean modified;
    Long noteId;
    Long riskSnapshotId;
    LocalDate riskBaseDate;
    @Version long revision;
    protected ReportArchive(){}
}
