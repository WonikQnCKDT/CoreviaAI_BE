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

    private static String particle(String text,String consonant,String vowel){
        if(text.isEmpty())return consonant;
        char last=text.charAt(text.length()-1);
        if(last>='가'&&last<='힣')return (last-'가')%28==0?vowel:consonant;
        if(last>='0'&&last<='9')return "013678".indexOf(last)>=0?consonant:vowel;
        return consonant;
    }

    /** Only unambiguous source fragments become sentences; otherwise quote
     * the verified record. Source table cells and references stay unchanged. */
    static String prose(String item){
        String raw=withoutRef(item);
        String ref=item.substring(raw.length());
        raw=ReportSynthesis.shorten(raw);
        if(raw.matches(".*(습니다|입니다|세요)[.!?]?$"))
            return raw+(raw.matches(".*[.!?]$")?"":".")+ref;
        var done=Pattern.compile("^(.+?) (완료|수행|통과)$").matcher(raw);
        if(done.matches()&&!raw.matches(".*(미완료|미확정|보류|취소|예정|목표|여부|불가|실패|아직|않|못|없|제외|일부만|조건|경우|제안|검토|요청|내일|차주|다음 주|다음주|향후|예상|가정|계획).*")){
            String target=done.group(1);
            if(target.matches(".*[가-힣]$")&&!target.contains(" = ")){
                String object=target.matches(".*[을를]$")?target:target+particle(target,"을","를");
                return object+" "+done.group(2)+"했습니다."+ref;
            }
        }
        var state=Pattern.compile("^(.+?) (미확정|미완료|보류|대기|진행 중|검토 중|예정)$").matcher(raw);
        if(state.matches()&&!raw.contains(" = ")&&state.group(1).matches(".*[가-힣]$")){
            String target=state.group(1);
            return target+particle(target,"은","는")+" "+state.group(2)+(state.group(2).equals("검토 중")||state.group(2).equals("진행 중")?"입니다.":" 상태입니다.")+ref;
        }
        if(!raw.contains(" = ")&&raw.matches(".*[가-힣]$")){
            var count=Pattern.compile("^(.+? [0-9]+(?:[.]?[0-9]+)?(?:건|대|명|개))$").matcher(raw);
            if(count.matches())return raw+particle(raw,"이","가")+" 기록되어 있습니다."+ref;
            if(raw.endsWith(" 확인"))return raw+" 내용이 기록되어 있습니다."+ref;
        }
        return "‘"+raw+"’ 내용이 기록되어 있습니다."+ref;
    }

    private String achievementProse(String item){
        String raw=withoutRef(item);
        var row=fields("업무|진척률|상태|비고",raw);
        // The same parsing as the visible table; do not infer progress from an
        // arbitrary percent in an issue, plan or meeting note.
        if(!row.get(1).isBlank() && row.get(2).isBlank() && row.get(3).isBlank()
                && !row.get(0).contains(" = ")&&row.get(1).matches("[0-9]+(?:[.][0-9]+)?%")){
            return row.get(0)+" 진척률은 "+row.get(1)+"입니다."+item.substring(raw.length());
        }
        return prose(concise(item,"업무|진척률|상태|비고"));
    }

    /** A scan-friendly overview: one verified statement per bullet.
     * Risk bullets retain the exact prefix for permission-based redaction. */
    private void summarySection(String name,List<String> items){
        out.append("## ").append(name).append("\n\n");
        if(items.isEmpty()){out.append(EMPTY).append("\n\n");return;}
        List<String> metrics=new ArrayList<>();
        for(String item:items){
            if(item.matches("^\\*\\*[^*]+\\*\\*$")){
                out.append("\n").append(item).append("\n\n");continue;
            }
            if(item.startsWith("리스크 요약 · ")||item.endsWith(" 기준 AI 리스크")
                ||item.startsWith("해당 기간에 저장된 AI 리스크")){
                metrics.add(item);continue;
            }
            out.append("- ").append(item).append('\n');
        }
        if(!metrics.isEmpty()){
            out.append("\n**AI 리스크 현황**\n\n");
            for(String metric:metrics)out.append("- ").append(metric).append('\n');
        }
        out.append('\n');
    }

    private static String plannedProse(String item){
        String raw=withoutRef(item);
        String ref=item.substring(raw.length());
        if(raw.endsWith(" 예정")&&!raw.contains(" = "))return raw+"입니다."+ref;
        return "향후 계획은 ‘"+raw+"’입니다."+ref;
    }

    private static String quoted(String item){
        String raw=withoutRef(item);
        return "기록된 내용은 ‘"+raw+"’입니다."+item.substring(raw.length());
    }

    private static int meetingPriority(String item,List<String> agenda,boolean unresolved){
        String raw=withoutRef(item);
        int score=0;
        for(String a:agenda)for(String token:withoutRef(a).split("\\s+"))
            if(token.length()>=2&&raw.contains(token))score+=5;
        if(raw.matches(".*[0-9]+(?:건|명|대|%|일).*"))score+=12;
        if(raw.matches(".*(보류|미확정|미결|실패|불가|지연).*"))score+=unresolved?7:3;
        if(raw.matches(".*(운영 전환|승인 일정).*"))score+=4;
        if(raw.length()<=30)score+=3;
        if(raw.length()>65)score-=5;
        if(raw.contains("별도 승인 후 결정"))score-=7;
        if(raw.contains("담당:")||raw.contains("기한:"))score+=12;
        return score;
    }
    private static String meetingProse(String item){
        String concise=ReportSynthesis.shorten(item);
        String raw=withoutRef(concise),ref=concise.substring(raw.length());
        var action=Pattern.compile("^(.+?) (검토|확인|공유)$").matcher(raw);
        if(action.matches()&&action.group(1).matches(".*[가-힣]$")
            &&!raw.matches(".*(예정|요청|미확정|보류|불가|여부|계획|아직|않|못|없|제외|일부만|조건|경우).*")){
            String target=action.group(1);
            String object=target.matches(".*[을를]$")?target:target+particle(target,"을","를");
            return object+" "+action.group(2)+"했습니다."+ref;
        }
        return "‘"+raw+"’에 대해 논의했습니다."+ref;
    }

    private record MeetingItem(String agenda,String text,String refs,String owner,String due,String ownerRefs,String dueRefs){}
    private static String refs(String a,String b){
        var ids=new TreeSet<Integer>();
        for(String value:List.of(a,b)){
            var m=Pattern.compile("〔자료 ([0-9]+(?:, 자료 [0-9]+)*)〕").matcher(value);
            while(m.find())for(String id:m.group(1).split(", 자료 "))ids.add(Integer.parseInt(id));
        }
        return ids.isEmpty()?"":" 〔자료 "+String.join(", 자료 ",ids.stream().map(String::valueOf).toList())+"〕";
    }
    private static boolean sharedSource(String a,String b){
        var x=new HashSet<>(Arrays.asList(a.replaceAll("[^0-9,]","").split(",")));
        return Arrays.stream(b.replaceAll("[^0-9,]","").split(",")).anyMatch(v->!v.isBlank()&&x.contains(v));
    }
    private static String explicitAgenda(String text,List<String> names){
        var matches=names.stream().filter(a->a.length()>=2&&a.length()<=80&&!a.contains(" = ")&&text.contains(a)).toList();
        return matches.size()==1?matches.get(0):"";
    }
    private List<MeetingItem> meetingItems(String section,List<String> names){
        var raw=new ArrayList<MeetingItem>();
        boolean action=section.equals("후속 조치");
        for(String item:lines(section)){
            String text=withoutRef(item),ref=item.substring(text.length());
            var row=action?fields("할 일|담당|기한",text):List.of(text,"","");
            String task=row.get(0),owner=row.get(1),due=row.get(2);
            String agenda=explicitAgenda(task,names);
            // Only remove a literal agenda prefix, not substantive wording.
            if(!agenda.isEmpty()&&task.startsWith(agenda+" · "))task=task.substring(agenda.length()+3);
            raw.add(new MeetingItem(agenda,task,ref,owner,due,owner.isBlank()?"":ref,due.isBlank()?"":ref));
        }
        var byText=new LinkedHashMap<String,List<MeetingItem>>();
        raw.forEach(r->byText.computeIfAbsent(r.text(),k->new ArrayList<>()).add(r));
        var result=new ArrayList<MeetingItem>();
        for(var same:byText.values()){
            var explicit=same.stream().map(MeetingItem::agenda).filter(x->!x.isBlank()).distinct().toList();
            // A duplicate without an agenda may inherit its link only when
            // the exact wording is explicitly associated with one agenda.
            var groups=new LinkedHashMap<String,List<MeetingItem>>();
            for(var r:same){
                String agenda=r.agenda();
                if(agenda.isBlank()&&explicit.size()==1&&(action||same.stream().anyMatch(x->!x.agenda().isBlank()&&sharedSource(x.refs(),r.refs()))))
                    agenda=explicit.get(0);
                groups.computeIfAbsent(agenda,k->new ArrayList<>()).add(r);
            }
            for(var entry:groups.entrySet()){
                var rows=entry.getValue();
                var owners=rows.stream().map(MeetingItem::owner).filter(x->!x.isBlank()).distinct().toList();
                var dues=rows.stream().map(MeetingItem::due).filter(x->!x.isBlank()).distinct().toList();
                if(owners.size()>1||dues.size()>1){
                    // Conflicting metadata is not merged or silently overwritten.
                    rows.forEach(result::add);
                    continue;
                }
                String all="",ownerRefs="",dueRefs="";
                for(var r:rows){all=refs(all,r.refs());ownerRefs=refs(ownerRefs,r.ownerRefs());dueRefs=refs(dueRefs,r.dueRefs());}
                result.add(new MeetingItem(entry.getKey(),rows.get(0).text(),all,owners.isEmpty()?"":owners.get(0),dues.isEmpty()?"":dues.get(0),ownerRefs,dueRefs));
            }
        }
        return result;
    }
    private void meetingGroup(String title,List<MeetingItem> items,boolean action){
        if(items.isEmpty())return;
        out.append(title).append("\n\n");
        var narrative=new ArrayList<String>();
        var structured=new ArrayList<List<String>>();
        for(var item:items){
            if(action&&(!item.owner().isBlank()||!item.due().isBlank()))
                structured.add(List.of((item.agenda().isBlank()||item.text().contains(item.agenda())?"":item.agenda()+" · ")+item.text()+item.refs(),item.owner()+item.ownerRefs(),item.due()+item.dueRefs()));
            else narrative.add(item.text()+item.refs());
        }
        ReportReadability.bullets(out,narrative);
        if(!structured.isEmpty())table("할 일|담당|기한",structured);
    }
    private void meetingDetail(){
        var names=lines("안건").stream().map(ReportTemplateLayout::withoutRef).distinct().toList();
        var talks=meetingItems("주요 논의 내용",names);
        var decisions=meetingItems("결정 사항",names);
        var actions=meetingItems("후속 조치",names);
        section("안건",lines("안건"));
        int index=1;
        for(String name:names){
            var t=talks.stream().filter(x->name.equals(x.agenda())).toList();
            var d=decisions.stream().filter(x->name.equals(x.agenda())).toList();
            var a=actions.stream().filter(x->name.equals(x.agenda())).toList();
            if(t.isEmpty()&&d.isEmpty()&&a.isEmpty())continue;
            if(index==1)out.append("## 안건별 논의 및 후속 조치\n\n");
            out.append("### ").append(index++).append(". 안건 · ").append(name).append("\n\n");
            meetingGroup("#### 주요 논의 내용",t.stream().filter(x->!x.text().matches(".*(미확정|보류|대기|불가|미결|미완료).*")).toList(),false);
            meetingGroup("#### 미해결 논의 및 확인 사항",t.stream().filter(x->x.text().matches(".*(미확정|보류|대기|불가|미결|미완료).*")).toList(),false);
            meetingGroup("#### 결정 사항",d,false);
            meetingGroup("#### 후속 조치",a,true);
        }
        // Unassigned items remain separate; no guessing based on topic words.
        meetingGroup("## 연결 안건 미확인 — 논의 내용",talks.stream().filter(x->x.agenda().isBlank()).toList(),false);
        var unresolved=decisions.stream().filter(x->x.agenda().isBlank()).toList();
        if(decisions.isEmpty())section("결정 사항",List.of());
        else meetingGroup("## 결정 사항 (연결 안건 미확인)",unresolved,false);
        meetingGroup("## 후속 조치 (연결 안건 미확인)",actions.stream().filter(x->x.agenda().isBlank()).toList(),true);
        section("다음 회의",lines("다음 회의"));
    }

    private void meeting() {
        grid(null,"회의 정보","일시|장소|진행|기록",null);
        out.append("**참석자:** ").append(lines("참석자").isEmpty()?EMPTY:String.join(", ",lines("참석자"))).append("\n\n");
        var brief = new ArrayList<String>();
        if(!lines("안건").isEmpty())brief.add("**주요 안건**");
        lines("안건").stream().limit(3).forEach(brief::add);
        if(!lines("결정 사항").isEmpty())brief.add("**기록된 결정 사항**");
        lines("결정 사항").stream().limit(2).forEach(x->{
            String raw=withoutRef(x),ref=x.substring(raw.length());
            if(raw.endsWith("하기로 확정")&&!raw.matches(".*(미확정|보류|취소|예정|여부).*"))
                brief.add(raw+"했습니다."+ref);
            else brief.add("결정 사항으로 ‘"+raw+"’ 내용이 기록되었습니다."+ref);
        });
        var talk=lines("주요 논의 내용");
        if(!talk.isEmpty())brief.add("**주요 논의 및 확인 사항**");
        talk.stream().filter(x->!x.matches(".*(미확정|보류|대기|불가|미결).*"))
            .sorted(Comparator.comparingInt((String x)->meetingPriority(x,lines("안건"),false)).reversed()).limit(2)
            .forEach(x->brief.add(meetingProse(x)));
        talk.stream().filter(x->x.matches(".*(미확정|보류|대기|불가|미결).*"))
            .sorted(Comparator.comparingInt((String x)->meetingPriority(x,lines("안건"),true)).reversed()).limit(2)
            .forEach(x->brief.add(prose(x)));
        var actions=lines("후속 조치");
        if(!actions.isEmpty()){
            brief.add("**후속 조치**");
            var distinctActions=meetingItems("후속 조치",lines("안건").stream().map(ReportTemplateLayout::withoutRef).distinct().toList());
            brief.add("후속 조치 기록은 "+distinctActions.size()+"건입니다.");
            distinctActions.stream().map(x->(x.agenda().isBlank()||x.text().contains(x.agenda())?"":x.agenda()+" · ")+x.text()+x.refs())
                .sorted(Comparator.comparingInt((String x)->meetingPriority(x,lines("안건"),false)).reversed()).limit(2)
                .forEach(x->brief.add(plannedProse(x)));
        }
        summarySection("핵심 요약",brief);
        meetingDetail();
    }

    private static boolean referencesOrigin(String text,List<Source> notes,boolean personal){
        var ref=Pattern.compile("〔자료 ([0-9]+(?:, 자료 [0-9]+)*)〕").matcher(text);
        while(ref.find())for(String element:ref.group(1).split(", 자료 ")){
            int n=Integer.parseInt(element);
            if(n>=1&&n<=notes.size()&&notes.get(n-1).personal()==personal)return true;
        }
        return false;
    }

    private void report(boolean weekly,String project,String author,String period,LocalDate cutoff,List<Source> notes) {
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
            summary.add(entry.getKey()+" 수치가 달라 확인이 필요합니다: "+String.join(" / ",values)+" · 작성일과 진척 기준을 확인해 주세요.");
        }
        var overview=lines(weekly?"금주 진행 현황":"누적 진행 현황");
        if(summary.isEmpty())overview.stream().filter(x->x.startsWith("자료별 수치가 달라")).forEach(summary::add);
        lines("입력 요약").stream().limit(2).forEach(summary::add);
        if(!done.isEmpty()){
            var selected=done.stream().filter(x->overview.contains(x)).toList();
            var choices=new ArrayList<>(selected);
            done.stream().filter(x->!choices.contains(x)).forEach(choices::add);
            var highlights=choices.stream().filter(x->{
                var cells=fields("업무|진척률|상태|비고",withoutRef(x));
                return progress.getOrDefault(cells.get(0),Map.of()).size()<2;
            }).limit(3).toList();
            if(!highlights.isEmpty())summary.add("**주요 실적**");
            highlights.forEach(x->summary.add(achievementProse(x)));
        }
        if(!issues.isEmpty())summary.add("**주요 이슈 및 확인 사항**");
        var deficits=issues.stream().filter(x->!capacity(x).equals(x)).toList();
        for(String item:deficits){
            String raw=withoutRef(item);
            var load=LOAD.matcher(raw);
            if(load.matches()){
                var gap=new java.math.BigDecimal(load.group(2)).subtract(new java.math.BigDecimal(load.group(3)));
                summary.add("노트에 따르면 "+load.group(1)+ "필요 공수는 "+load.group(2)+"MD이며, 가용 공수 "+load.group(3)+"MD 대비 "+gap.stripTrailingZeros().toPlainString()+"MD가 부족합니다."+item.substring(raw.length()));
            }
        }
        issues.stream().filter(x->!deficits.contains(x)).limit(2)
            .forEach(x->summary.add(prose(concise(x,"내용|영향|대응"))));
        if(!plans.isEmpty()){
            summary.add(weekly?"**다음 주 주요 계획**":"**향후 주요 계획**");
            String first=plans.stream().filter(x->!deficits.isEmpty()&&x.contains("재배분")).findFirst().orElse(plans.get(0));
            var plan=fields("업무|목표|기한",withoutRef(first));
            boolean expired=false;
            try {
                expired=LocalDate.parse(plan.get(2).replace('.','-').replace('/','-')).isBefore(cutoff);
            } catch(DateTimeException ignored) { /* Unknown date stays unclassified. */ }
            summary.add((expired?"기한이 경과하여 완료 여부를 확인해 주세요. ":"")+plannedProse(concise(first,"업무|목표|기한")));
            plans.stream().filter(x->!x.equals(first)).limit(1)
                .forEach(x->summary.add(plannedProse(concise(x,"업무|목표|기한"))));
        }
        if(!deficits.isEmpty() && overview.stream().anyMatch(x->x.startsWith("리스크 요약 · 업무 과부하 · ") && x.matches(".*과부하 위험 [1-9][0-9]*명.*")))
            summary.add("노트의 공수 부족 대상과 리스크 분석의 과부하 대상이 같은지 확인해 주세요.");
        // Add an eligible overview item when one selected source origin would
        // otherwise disappear because the template limits each section.
        for(boolean personal:List.of(true,false)){
            boolean represented=summary.stream().anyMatch(x->referencesOrigin(x,notes,personal));
            if(!represented)overview.stream().filter(x->!x.startsWith("리스크 요약 · ")
                    &&referencesOrigin(x,notes,personal)).findFirst()
                .ifPresent(x->summary.add(quoted(x)));
        }
        // Preserve the exact access-controlled prefixes used by PeriodRisk.shared.
        overview.stream().filter(x->x.startsWith("리스크 요약 · ")||x.endsWith(" 기준 AI 리스크")
            ||x.startsWith("해당 기간에 저장된 AI 리스크")).forEach(summary::add);
        summarySection(weekly?"이번 주 요약":"누적 진행 현황",List.copyOf(summary));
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
        else layout.report(kind==Kind.WEEKLY,project,author,start+" ~ "+end,today.isBefore(end)?today:end,notes);
        // Keep risk redaction patterns and private source labels unchanged.
        return (ReportReadability.organize(layout.out.toString(),kind==Kind.MEETING?layout.lines("안건"):List.of())+verified.substring(tail)).strip();
    }
}
