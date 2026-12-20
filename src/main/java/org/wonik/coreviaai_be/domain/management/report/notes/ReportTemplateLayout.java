package org.wonik.coreviaai_be.domain.management.report.notes;

import java.time.LocalDate;
import java.time.DateTimeException;
import java.util.*;
import java.util.regex.Pattern;
import static org.wonik.coreviaai_be.domain.management.report.notes.ReportEvidence.*;

/** Only validated output is displayed; raw cells are used solely for exact row matches. */
final class ReportTemplateLayout {
    private static final String EMPTY = "미기재";
    private static final String NONE = "참조 자료에 기록된 내용 없음";
    private static final Pattern REF = Pattern.compile(" 〔자료 [0-9]+(?:, 자료 [0-9]+)*〕$");
    private final Map<String,List<String>> sections = new LinkedHashMap<>();
    private final Map<String,List<String>> originals = new HashMap<>();
    private final StringBuilder out = new StringBuilder();

    private static List<String> cells(String line) {
        String s = line.strip().substring(1);
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.substring(0,s.length()-1);
        return Arrays.stream(s.split("(?<!\\\\)\\|",-1)).map(String::strip)
            .map(v -> REF.matcher(v.replace("\\|","|")).replaceFirst("").strip()).toList();
    }

    private void index(Source source) {
        String[] lines = source.body().split("\\R");
        for (int i=0; i+1<lines.length; i++) {
            if (!lines[i].strip().startsWith("|") || !lines[i+1].strip().startsWith("|")) continue;
            var names = cells(lines[i]);
            var sep = cells(lines[i+1]);
            if (names.size()!=sep.size() || !sep.stream().allMatch(v -> v.matches(":?-{3,}:?"))) continue;
            i++;
            while (i+1<lines.length && lines[i+1].strip().startsWith("|")) {
                var values = cells(lines[++i]);
                if (names.size()!=values.size()) continue;
                var parts = new ArrayList<String>();
                for (int j=0;j<names.size();j++) if (!values.get(j).isBlank())
                    parts.add(names.get(j)+" = "+values.get(j));
                String key = String.join("|",names)+"\n"+plain(String.join(" · ",parts));
                var row = values.stream().map(ReportEvidence::plain).toList();
                originals.merge(key,row,(a,b) -> a.equals(b)?a:List.of());
            }
        }
    }

    private List<String> lines(String key) {
        return sections.getOrDefault(key,List.of());
    }

    private void section(String name,List<String> items) {
        out.append("## ").append(name).append("\n\n");
        if (items.isEmpty()) out.append(EMPTY).append('\n');
        for (String item:items) out.append("- ").append(item).append('\n');
        out.append('\n');
    }

    private void row(List<String> values) {
        out.append("| ");
        for (String v:values) out.append(v.isBlank()?"—":v.replace("|","｜")).append(" | ");
        out.setLength(out.length()-1);
        out.append('\n');
    }

    private void table(String columns,List<List<String>> rows) {
        var names = List.of(columns.split("\\|"));
        row(names);
        row(Collections.nCopies(names.size(),"---"));
        if (rows.isEmpty()) {
            var empty = new ArrayList<>(Collections.nCopies(names.size(),"—"));
            empty.set(0,EMPTY);
            row(empty);
        }
        rows.forEach(this::row);
        out.append('\n');
    }

    private static final Pattern STATUS = Pattern.compile(
        "^(.+?)\\s+(미완료|완료|진행 중|진행중|보류|승인 대기|대기|중단|취소|미확정|통과)$");
    private static final Pattern PERCENT = Pattern.compile(
        "^([^%]+?)\\s+(?:진척률\\s*[:：]?\\s*)?((?:100(?:\\.0+)?|[0-9]{1,2}(?:\\.\\d+)?)%)$");
    private static final Pattern OWNER = Pattern.compile(
        "^(.+?)\\s*[,·]\\s*담당(?:자)?[:：]\\s*([^,·]+?)(?:\\s*[,·]\\s*기한[:：]\\s*(\\d{4}-\\d{2}-\\d{2}))?$");
    private static final Pattern DUE = Pattern.compile("^(.+?)\\s*[,·]\\s*기한[:：]\\s*(\\d{4}-\\d{2}-\\d{2})$");
    private static final Pattern LOAD = Pattern.compile(
        "^([^,=]{0,60}?)필요 공수 (\\d{1,6}(?:\\.\\d+)?)MD,\\s*가용 공수 (\\d{1,6}(?:\\.\\d+)?)MD[.]?$");

    private List<String> fields(String columns,String raw) {
        var original=originals.get(columns+"\n"+raw);
        if(original!=null && !original.isEmpty())return new ArrayList<>(original);
        var result=new ArrayList<>(Collections.nCopies(columns.split("\\|").length,""));
        result.set(0,raw);
        if(raw.contains(" = "))return result;
        if(columns.equals("업무|진척률|상태|비고")){
            var status=STATUS.matcher(raw);
            if(status.matches() && !status.group(1).matches(".*(미|아직|않은|제외|불가|아님|예정|및|목표|미달)$")){
                result.set(0,status.group(1));
                result.set(2,status.group(2));
            }
            var progress=PERCENT.matcher(result.get(0));
            if(progress.matches() && !progress.group(1).matches(".*(률|율|목표|달성률|실패율|불량률|비율|증가|감소|대비|성공률|오류율|예정|계획|통과율|가동률|절감률|점유율|부하율|할인율|수율|증가율|감소율|확률|효율|정확도|비중|개선율|커버리지|이상|이하|미만|초과|약)$")){
                result.set(0,progress.group(1));
                result.set(1,progress.group(2));
            }
        } else if(columns.equals("할 일|담당|기한")||columns.equals("업무|목표|기한")){
            var owner=OWNER.matcher(raw);
            var due=DUE.matcher(raw);
            if(columns.startsWith("할 일") && owner.matches()){
                result.set(0,owner.group(1).strip());
                result.set(1,owner.group(2).strip());
                result.set(2,Objects.toString(owner.group(3),""));
            } else if(due.matches()){
                result.set(0,due.group(1).strip());
                result.set(2,due.group(2));
            }
        }
        return result;
    }

    private static String withoutRef(String text) {
        return REF.matcher(text).replaceFirst("");
    }

    private static String capacity(String text) {
        String raw=withoutRef(text);
        var match=LOAD.matcher(raw);
        if(!match.matches())return text;
        var gap=new java.math.BigDecimal(match.group(2)).subtract(new java.math.BigDecimal(match.group(3)));
        if(gap.signum()<=0)return text;
        return raw+" → "+gap.stripTrailingZeros().toPlainString()+"MD 부족"+text.substring(raw.length());
    }

    private String concise(String text,String columns) {
        String raw=withoutRef(text);
        var row=originals.get(columns+"\n"+raw);
        if(row==null||row.isEmpty())return text;
        return String.join(" · ",row.stream().filter(x->!x.isBlank()).toList())+text.substring(raw.length());
    }

    private void grid(String title,String key,String columns,LocalDate cutoff) {
        if (title!=null) out.append("## ").append(title).append("\n\n");
        var active = new ArrayList<List<String>>();
        var past = new ArrayList<List<String>>();
        for (String text:lines(key)) {
            var ref = REF.matcher(text);
            String suffix = ref.find()?ref.group():"";
            String raw = text.substring(0,text.length()-suffix.length());
            var values = fields(columns,raw);
            int label = title==null?1:0;
            values.set(label,(values.get(label).isBlank()?EMPTY:values.get(label))+suffix);
            boolean late = false;
            if (cutoff!=null) {
                try {
                    late = LocalDate.parse(values.get(2).replace('.','-').replace('/','-')).isBefore(cutoff);
                } catch (DateTimeException ignored) {
                    // Do not assume a year or deadline for an incomplete date.
                }
            }
            (late?past:active).add(values);
        }
        table(columns,active);
        if (!past.isEmpty()) {
            out.append("**기한 경과 · 완료 여부 확인 필요**\n\n");
            table(columns,past);
        }
    }

    private void meeting() {
        grid(null,"회의 정보","일시|장소|진행|기록",null);
        out.append("**참석자:** ").append(lines("참석자").isEmpty()?EMPTY:String.join(", ",lines("참석자"))).append("\n\n");
        var brief = new ArrayList<String>();
        lines("안건").stream().limit(1).forEach(brief::add);
        lines("결정 사항").stream().limit(2).forEach(x->brief.add("결정: "+x));
        var talk=lines("주요 논의 내용");
        talk.stream().filter(x->x.matches(".*(미확정|보류|대기|불가|미결).*")).limit(2)
            .forEach(x->brief.add("확인 필요: "+x));
        if(brief.isEmpty())talk.stream().findFirst().ifPresent(brief::add);
        var actions=lines("후속 조치");
        if(!actions.isEmpty())brief.add("후속 조치 "+actions.size()+"건 · "+concise(actions.get(0),"할 일|담당|기한"));
        section("핵심 요약",brief);
        section("안건",lines("안건"));
        section("논의 내용",lines("주요 논의 내용"));
        section("결정 사항",lines("결정 사항"));
        grid("할 일","후속 조치","할 일|담당|기한",null);
        section("다음 회의",lines("다음 회의"));
    }

    private void report(boolean weekly,String project,String author,String period,LocalDate cutoff) {
        if (weekly) out.append("**프로젝트:** ").append(plain(project)).append("　 **보고 기간:** ").append(period).append("\n\n");
        else table("프로젝트명|보고 기간|작성자",List.of(List.of(plain(project),period,plain(author))));
        var summary = new LinkedHashSet<String>();
        var done=lines(weekly?"금주 실적":"주요 수행 실적");
        var issues=lines("주요 이슈 및 확인 사항");
        var plans=lines(weekly?"차주 계획":"향후 추진 계획");
        var progress=new LinkedHashMap<String,Map<String,List<String>>>();
        for(String text:done){
            String raw=withoutRef(text);
            var row=fields("업무|진척률|상태|비고",raw);
            if(row.get(0).isBlank()||!row.get(1).matches("[0-9]+(?:[.][0-9]+)?%"))continue;
            var value=new java.math.BigDecimal(row.get(1).replace("%","")).stripTrailingZeros().toPlainString()+"%";
            progress.computeIfAbsent(row.get(0),x->new LinkedHashMap<>())
                .computeIfAbsent(value,x->new ArrayList<>()).add(row.get(1)+text.substring(raw.length()));
        }
        for(var entry:progress.entrySet())if(entry.getValue().size()>1){
            var values=entry.getValue().values().stream().flatMap(List::stream).toList();
            summary.add(entry.getKey()+" 수치가 달라 확인 필요: "+String.join(" / ",values)+" · 작성일과 진척 기준 확인");
        }
        var overview=lines(weekly?"금주 진행 현황":"누적 진행 현황");
        if(summary.isEmpty())overview.stream().filter(x->x.startsWith("자료별 수치가 달라")).forEach(summary::add);
        lines("입력 요약").stream().limit(2).forEach(summary::add);
        if(!done.isEmpty()){
            var selected=done.stream().filter(x->overview.contains(x)).toList();
            var choices=selected.isEmpty()?done:selected;
            choices.stream().filter(x->{
                var cells=fields("업무|진척률|상태|비고",withoutRef(x));
                return progress.getOrDefault(cells.get(0),Map.of()).size()<2;
            }).limit(2).forEach(x->summary.add("주요 실적: "+concise(x,"업무|진척률|상태|비고")));
        }
        var deficits=issues.stream().filter(x->!capacity(x).equals(x)).toList();
        for(String item:deficits)summary.add("인력: "+capacity(item));
        issues.stream().filter(x->!deficits.contains(x)).limit(1)
            .forEach(x->summary.add("확인 사항: "+concise(x,"내용|영향|대응")));
        if(!plans.isEmpty()){
            String first=plans.stream().filter(x->!deficits.isEmpty()&&x.contains("재배분")).findFirst().orElse(plans.get(0));
            var plan=fields("업무|목표|기한",withoutRef(first));
            boolean expired=false;
            try {
                expired=LocalDate.parse(plan.get(2).replace('.','-').replace('/','-')).isBefore(cutoff);
            } catch(DateTimeException ignored) { /* Unknown date stays unclassified. */ }
            summary.add((expired?"기한 경과 · 완료 여부 확인: ":"계획: ")+concise(first,"업무|목표|기한"));
        }
        if(!deficits.isEmpty() && overview.stream().anyMatch(x->x.startsWith("리스크 요약 · 업무 과부하 · ") && x.matches(".*과부하 위험 [1-9][0-9]*명.*")))
            summary.add("확인 필요: 노트의 공수 부족 대상과 리스크 분석의 과부하 대상이 같은지 대조");
        // Preserve the exact access-controlled prefixes used by PeriodRisk.shared.
        overview.stream().filter(x->x.startsWith("리스크 요약 · ")||x.endsWith(" 기준 AI 리스크")
            ||x.startsWith("해당 기간에 저장된 AI 리스크")).forEach(summary::add);
        section(weekly?"이번 주 요약":"누적 진행 현황",List.copyOf(summary));
        grid(weekly?"이번 주 실적":"누적 실적",weekly?"금주 실적":"주요 수행 실적","업무|진척률|상태|비고",null);
        grid(weekly?"다음 주 계획":"향후 계획",weekly?"차주 계획":"향후 추진 계획","업무|목표|기한",cutoff);
        grid("이슈·리스크","주요 이슈 및 확인 사항","내용|영향|대응",null);
        section("도움 필요",lines("도움 필요"));
    }

    static String format(Kind kind,List<Source> notes,String verified,String project,String author,
                         LocalDate start,LocalDate end,LocalDate today) {
        if (kind==Kind.RISK) throw new IllegalArgumentException("PDF");
        var layout = new ReportTemplateLayout();
        notes.forEach(layout::index);
        String heading = "";
        int tail = verified.length();
        var boundary = Pattern.compile("(?m)^## (?:AI 리스크 분석 결과|참조 자료)\\s*$").matcher(verified);
        if (boundary.find()) tail=boundary.start();
        for (String line:verified.substring(0,tail).split("\\R")) {
            if (line.startsWith("## ")) { heading=line.substring(3).strip(); continue; }
            String item = line.replaceFirst("^- ","").strip();
            if (!item.isBlank() && !item.equals(NONE))
                layout.sections.computeIfAbsent(heading,h -> new ArrayList<>()).add(item);
        }
        if (kind==Kind.MEETING) layout.meeting();
        else layout.report(kind==Kind.WEEKLY,project,author,start+" ~ "+end,today.isBefore(end)?today:end);
        // Keep risk redaction patterns and private source labels unchanged.
        return layout.out.append(verified.substring(tail)).toString().strip();
    }
}
