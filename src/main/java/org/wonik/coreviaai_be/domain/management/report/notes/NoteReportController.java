package org.wonik.coreviaai_be.domain.management.report.notes;

import java.time.*;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.*;
import org.wonik.global.common.response.ApiResponse;
import org.wonik.global.jwt.LoginUser;
import org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.*;
import org.wonik.coreviaai_be.domain.management.report.notes.ReportArchiveService.View;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;

@RestController
@RequestMapping("/api/projects/{projectId}/note-reports")
@RequiredArgsConstructor
public class NoteReportController {
    private final ReportNotes notes;
    private final ReportRanker ranker;
    private final ReportArchiveService archive;
    private final Clock clock;
    private final org.wonik.coreviaai_be.domain.management.risk.service.RiskManualAnalysisService manual;
    private final org.wonik.coreviaai_be.domain.management.risk.service.RiskReportService riskReports;
    private final org.wonik.coreviaai_be.domain.management.risk.report.RiskReportPdfRenderer pdfRenderer;
    private final org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationExplanationService riskExplanations;
    public record Selection(@NotNull Kind kind,LocalDate week,@NotEmpty @Size(max=30) List<@NotNull @Positive Long> noteIds){}
    public record Edit(@NotBlank @Size(max=200) String title,@NotBlank @Size(max=50000) String body,
                       @NotNull @PositiveOrZero Long revision,@AssertTrue boolean confirmed){}
    public record RiskSave(@NotNull @Positive Long snapshotId,@NotBlank @Size(max=200) String title){}
    public record Folder(@NotNull @Positive Long folderId){}
    public record Dates(LocalDate asOf,LocalDate start,LocalDate end,int workdays){}

    @ModelAttribute
    public void noCache(HttpServletResponse response){response.setHeader("Cache-Control","no-store");}

    @GetMapping("/sources")
    public ApiResponse<List<ReportNotes.Item>> sources(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,
            @RequestParam Kind kind,@RequestParam(required=false) LocalDate week,
            @RequestParam boolean personal,@RequestParam(required=false) Long before){
        return ApiResponse.success(notes.list(user.userId(),projectId,kind,week,personal,before));
    }

    @PostMapping("/drafts")
    public ApiResponse<View> create(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,
                                   @Valid @RequestBody Selection selection, AuditActor actor){
        long started=System.nanoTime();
        long uid=user.userId();
        var input=notes.load(uid,projectId,selection.kind(),selection.week(),selection.noteIds());
        List<Fact> facts;
        try { facts=ReportEvidence.extract(selection.kind(),input.notes()); }
        catch(IllegalArgumentException invalid){ throw new CustomException(ErrorCode.INVALID_QUERY_RANGE); }
        var risk=notes.risk(uid,projectId,selection.kind(),input.period());
        String supplement=notes.riskSupplement(uid,projectId,selection.kind(),input.period(),risk);
        long remaining=26000-(System.nanoTime()-started)/1_000_000;
        Result result=ranker.summarize(selection.kind(),input.notes(),facts,risk,remaining);
        return ApiResponse.success(archive.draft(uid,projectId,selection.kind(),selection.week(),selection.noteIds(),input,result,actor,supplement));
    }

    @GetMapping
    public ApiResponse<List<View>> list(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,
        @RequestParam(required=false) Kind kind,@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="1") int page){
        return ApiResponse.success(archive.list(user.userId(),projectId,kind,search,page));
    }
    /** 기존 배열 응답을 유지하면서 전체 건수를 필요로 하는 화면에 별도 응답을 제공한다. */
    @GetMapping("/page")
    public ApiResponse<ReportArchiveService.ReportPage> page(
            @AuthenticationPrincipal LoginUser user, @PathVariable long projectId,
            @RequestParam(required=false) Kind kind, @RequestParam(defaultValue="") String search,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="10") int size,
            @RequestParam(defaultValue="LATEST") String sort) {
        return ApiResponse.success(archive.page(user.userId(), projectId, kind, search, page, size, sort));
    }

    @GetMapping("/{id}")
    public ApiResponse<View> read(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,@PathVariable UUID id){
        return ApiResponse.success(archive.read(user.userId(),projectId,id));
    }
    @PutMapping("/{id}")
    public ApiResponse<View> save(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,@PathVariable UUID id,
                                 @Valid @RequestBody Edit edit){
        return ApiResponse.success(archive.publish(user.userId(),projectId,id,edit.revision(),edit.title(),edit.body(),edit.confirmed()));
    }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,@PathVariable UUID id,
                       @RequestParam long revision){archive.remove(user.userId(),projectId,id,revision);}
    @PostMapping("/{id}/note")
    public ApiResponse<Long> reflect(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,@PathVariable UUID id,
                                    @Valid @RequestBody Folder target,AuditActor actor){
        return ApiResponse.success(archive.reflect(user.userId(),projectId,id,target.folderId(),actor));
    }
    @GetMapping("/{id}/markdown")
    public ResponseEntity<String> download(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,@PathVariable UUID id){
        var report=archive.read(user.userId(),projectId,id);
        if(report.kind()==Kind.RISK)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=report-"+id+".md")
            .contentType(MediaType.parseMediaType("text/markdown;charset=UTF-8")).body("# "+report.title()+"\n\n"+report.document());
    }
    @GetMapping("/{id}/html")
    public ResponseEntity<String> html(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,@PathVariable UUID id){
        var report=archive.read(user.userId(),projectId,id);
        if(report.kind()==Kind.RISK)throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=report-"+id+".html")
            .header("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'")
            .header("X-Content-Type-Options","nosniff")
            .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .body(ReportHtml.render(report.title(),report.document(),report.tag().name()));
    }
    @PostMapping("/risk-pdf")
    public ApiResponse<View> saveRisk(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,
                                    @Valid @RequestBody RiskSave request) throws java.io.IOException{
        // Existing service enforces internal PM and same-project manual snapshot.
        var selected=manual.find(user.userId(),projectId,request.snapshotId());
        var data=riskReports.find(user.userId(),projectId,selected.snapshotId());
        // Cache only: same authorized analysis and viewer as the PDF download.
        // A cache miss is represented as rule-based, never a new API call.
        var advice=riskExplanations.cachedAdvice(user.userId(),data.recommendations());
        String conclusion=pdfRenderer.conclusionMarkdown(data,advice);
        byte[] pdf=pdfRenderer.render(data,advice);
        return ApiResponse.success(archive.storePdf(user.userId(),projectId,selected.snapshotId(),
            selected.baseDate(),selected.startDate(),selected.endDate(),request.title(),pdf,
            ReportRiskMarkdown.render(data,LocalDate.MIN,selected.baseDate(),conclusion)));
    }
    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,@PathVariable UUID id){
        byte[] bytes=archive.pdf(user.userId(),projectId,id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
            .header("Content-Disposition","attachment; filename=risk-report-"+id+".pdf")
            .header("X-Content-Type-Options","nosniff").cacheControl(CacheControl.noStore())
            .contentLength(bytes.length).body(bytes);
    }
    @GetMapping("/risk-period")
    public ApiResponse<Dates> period(@AuthenticationPrincipal LoginUser user,@PathVariable long projectId,
        @RequestParam(required=false) LocalDate start,@RequestParam(required=false) LocalDate end){
        var project=notes.member(user.userId(),projectId);
        LocalDate today=clock.instant().atZone(ReportNotes.SEOUL).toLocalDate();
        LocalDate base=today; // Same as RiskManualAnalysisService.
        try{
            var defaults=RiskAnalysisPeriod.defaultFor(base);
            if(project.getStartDate()!=null && today.isBefore(project.getStartDate()))
                throw new IllegalArgumentException();
            LocalDate first=start==null?defaults.startDate():start;
            LocalDate limit=project.getEndDate();
            if(limit!=null && defaults.startDate().isAfter(limit)) limit=null;
            LocalDate last=end;
            if(last==null){
                if(limit!=null) last=limit.isAfter(first.plusDays(89))?first.plusDays(89):limit;
                else last=defaults.endDate();
            }
            if(limit!=null && last.isAfter(limit)) throw new IllegalArgumentException();
            var p=new RiskAnalysisPeriod(first,last);
            if(!p.startDate().equals(defaults.startDate()))
                throw new IllegalArgumentException();
            p.validateFor(base);
            return ApiResponse.success(new Dates(base,p.startDate(),p.endDate(),p.workdayCount(base)));
        }catch(IllegalArgumentException | DateTimeException invalid){throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);}
    }
}
