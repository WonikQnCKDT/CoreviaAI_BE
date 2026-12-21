package org.wonik.coreviaai_be.domain.management.report.notes;

import java.time.*;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/** 선택 노트와 요약의 근거를 연결한다. */
public final class ReportEvidence {
    private ReportEvidence() {}
    public enum Kind { PROGRESS, WEEKLY, MEETING, RISK }
    public record Source(long id, LocalDate date, String body, boolean personal,String title) {
        public Source(long id,LocalDate date,String body,boolean personal){
            this(id,date,body,personal,"프로젝트 노트");
        }
    }
    public record Fact(int id, int source, String section, String text) {}
    public record Result(String markdown, boolean ranked, List<Integer> evidenceIds,String reason,int rewritten,boolean combined) {
        public Result(String markdown,boolean ranked,List<Integer> ids){
            this(markdown,ranked,ids,ranked?"ACCEPTED":"NO_RESPONSE",0,false);
        }
    }
    public record Highlight(List<Integer> ids,String summary) {}
    public record Answer(List<Highlight> highlights,List<String> riskIds) {}
    static Result summarize(Kind kind,List<Source> notes,List<Fact> facts,Answer answer,PeriodRisk risk){
        if(answer==null||answer.highlights()==null||answer.highlights().size()>300)
            return render(kind,notes,facts,"",risk,List.of());
        StringBuilder lines=new StringBuilder();
        for(var h:answer.highlights()){
            if(h==null||h.ids()==null||h.ids().isEmpty()||h.ids().size()>6||
                h.ids().stream().anyMatch(i->i==null||i<=0||i>facts.size())||
                h.summary()==null||h.summary().isBlank()||h.summary().length()>2000||
                h.summary().contains("|")||h.summary().matches("(?s).*\\R.*"))continue;
            String summary=h.summary().strip();
            if(summary.equals("KEEP")){
                if(h.ids().size()!=1)continue;
                var f=facts.get(h.ids().get(0)-1);
                if(f.id()!=h.ids().get(0)||f.text().contains("|")||f.text().matches("(?s).*\\R.*"))continue;
                if(!fixed(f.section(),f.text()) && f.text().length()>30&&!MEASURE.matcher(f.text()).find()&&!f.text().contains("담당자")
                    &&!Set.of("참석자","결정 사항","후속 조치").contains(f.section()))continue;
                summary=f.text();
            }
            lines.append(String.join(",",h.ids().stream().map(String::valueOf).toList()))
                .append('|').append(summary).append('\n');
        }
        return render(kind,notes,facts,lines.toString(),risk,answer.riskIds());
    }
    private static final Pattern HEADER = Pattern.compile("^#{1,6}\\s+");
    public static List<Fact> extract(Kind kind, List<Source> notes) {
        if(kind==Kind.RISK)throw new IllegalArgumentException("RISK");
        var facts = new ArrayList<Fact>();
        int length = 0;
        for (int n = 0; n < notes.size(); n++) {
            String section = kind==Kind.MEETING?"주요 논의 내용":kind==Kind.WEEKLY?"금주 실적":"주요 수행 실적";
            boolean skip = false;
            String header = "";
            String context = "";
            int before = facts.size();
            String[] lines = notes.get(n).body().split("\\R");
            for (int i=0; i<lines.length; i++) {
                String line = lines[i].strip();
                if (line.startsWith("|"))line=line.replaceAll(" 〔자료 [0-9]+(?:, 자료 [0-9]+)*〕(?=[ ]*\\|)","");
                if (line.matches("[0-9]+[.]") || line.equals("미기재") ||
                        line.equals("**기한 경과 · 완료 여부 확인 필요**")) continue;
                if (!skip && kind==Kind.MEETING && line.startsWith("**참석자:**")) {
                    section="참석자";
                    context="";
                    line=line.substring("**참석자:**".length()).strip();
                    if(line.isEmpty() || line.equals("미기재"))continue;
                }
                if (section.equals("다음 회의") && line.matches("-\\s*(일시|안건)\\s*[:：]"))continue;
                if (HEADER.matcher(line).find()) {
                    String title = HEADER.matcher(line).replaceFirst("").replaceAll("\\s+", "");
                    if (skip && line.startsWith("###")) continue;
                    if (kind!=Kind.MEETING && title.equals("이번주요약") && notes.get(n).body().contains("## 참조 자료")) {
                        skip=true;
                        continue;
                    }
                    skip = title.matches(".*(서버집계|핵심요약|참조자료|출처|AI리스크분석결과|공수분석|종합분석요약).*") || ((title.equals("누적진행현황")||title.equals("금주진행현황")) && notes.get(n).body().contains("## 참조 자료"));
                    section = classify(kind,title);
                    context = section.equals("확인 사항") && !title.equals("확인사항")
                        ? HEADER.matcher(line).replaceFirst("").strip()+" · " : "";
                    header = "";
                    continue;
                }
                if (line.startsWith("|") && i+1<lines.length && lines[i+1].strip().matches("[| :\\-]+")) {
                    String columns=line.replaceAll("\\s+","");
                    if (columns.equals("|프로젝트명|보고기간|작성자|")) {
                        i++;
                        while (i+1<lines.length && lines[i+1].strip().startsWith("|")) i++;
                        continue;
                    }
                    if (kind==Kind.MEETING && columns.equals("|일시|장소|진행|기록|")) {
                        section="회의 정보";
                        context="";
                    }
                }
                if (line.matches("\\|\\s*미기재\\s*\\|(?:\\s*—\\s*\\|)+"))continue;
                if (skip || line.isBlank() || line.startsWith("※") || line.matches("^\\*\\*(프로젝트|보고 기간|회의 기간|실적 기준일|분석 기준일|작성자):.*")
                        || line.matches("^선택된 [0-9]+건의 .*") || line.contains("참조 자료에 기록된 내용 없음")) continue;
                if (line.startsWith("|")) {
                    if (i+1<lines.length && lines[i+1].strip().matches("[| :\\-]+") && lines[i+1].contains("---")) {
                        header=line; i++; continue;
                    }
                    if (!header.isEmpty()) {
                        String[] names=header.split("(?<!\\\\)\\|",-1), values=line.split("(?<!\\\\)\\|",-1);
                        List<String> cells=new ArrayList<>();
                        for(int c=1;c<values.length;c++) if(!values[c].isBlank())
                            cells.add((c<names.length?names[c].strip()+" = ":"")+values[c].strip().replace("\\|","|"));
                        line=String.join(" · ",cells);
                    }
                } else header="";
                line=line.replaceFirst("^[-*+]\\s+","").strip();
                line=line.replaceAll("〔자료 [0-9]+(?:, 자료 [0-9]+)*〕","").strip();
                if (line.equals("기록 없음") || line.isBlank() || line.equals("-") || line.matches("[ |:~-]+")) continue;
                // Do not truncate long notes. Split prose at explicit sentence boundaries,
                // preserving each fact's source and section and retaining every sentence.
                String[] chunks=line.length()>300&&!line.contains("|")&&!fixed(section,line)
                    ?line.split("(?<=[.!?。])\\s+(?=[가-힣A-Za-z])"):new String[]{line};
                for(String chunk:chunks){
                    String fact=context+chunk.strip();
                    length+=fact.length();
                    if(length>16000 || facts.size()>=300 || fact.length()>2000)throw new IllegalArgumentException("LIMIT");
                    facts.add(new Fact(facts.size()+1,n+1,section,fact));
                }
            }
            if(before==facts.size())throw new IllegalArgumentException("EMPTY");
        }
        if(facts.isEmpty()) throw new IllegalArgumentException("EMPTY");
        return List.copyOf(facts);
    }
    private static boolean fixed(String section,String text){
        return text.contains(" = ") || section.equals("회의 정보") || section.equals("다음 회의");
    }

    private static String classify(Kind kind,String title){
        if(kind==Kind.MEETING && title.equals("다음회의"))return "다음 회의";
        if(kind!=Kind.MEETING && title.equals("도움필요"))return "도움 필요";
        if(kind!=Kind.MEETING && (title.equals("이번주요약")||title.equals("누적진행현황")))return "입력 요약";
        if(kind==Kind.MEETING){
            if(title.contains("참석"))return "참석자";
            if(title.contains("안건"))return "안건";
            if(title.matches("(주요)?(결정|합의|확정)(사항|내용)?"))return "결정 사항";
            if(!title.matches(".*(미확정|제안|보류|취소).*")&&title.matches(".*(할일|후속|조치사항|액션아이템).*"))return "후속 조치";
            return title.contains("논의")?"주요 논의 내용":"확인 사항";
        }
        if(title.matches(".*(이슈|위험|리스크|요청|문제|도움).*"))return "주요 이슈 및 확인 사항";
        if(title.matches(".*(미확정|보류|취소|미완료).*"))return "확인 사항";
        if(title.matches(".*(계획|차주|다음주|예정|향후|내일|후속).*"))return kind==Kind.WEEKLY?"차주 계획":"향후 추진 계획";
        if(title.matches(".*(실적|진행현황|수행내용|진척|오늘한일|완료).*"))return kind==Kind.WEEKLY?"금주 실적":"주요 수행 실적";
        return "확인 사항";
    }
    static String prompt(List<Fact> facts,UnaryOperator<String> mask){
        StringBuilder b=new StringBuilder();
        for(Fact f:facts)b.append(f.id()).append(" [자료 ").append(f.source()).append(" · ").append(f.section()).append("] ")
            .append(mask.apply(f.text()).replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]"," ")).append('\n');
        return b.toString();
    }
    private static final Pattern SIGNAL=Pattern.compile(
        "\\d+(?:[./:-]\\d+)*(?:%|MD|건|명|일|시간|주)?|미완료|완료|예정|승인|미확정|확정|보류|미정|지연|실패|취소|대기|검토|논의|반려|진행|불가|없|않|아님|제안|합의|결정|요청|필요|가용");
    private static List<String> signals(String s){
        return SIGNAL.matcher(s).results().map(m->m.group()).toList();
    }
    private static final Pattern WORD=Pattern.compile("[가-힣]+|[A-Za-z]+");
    private static boolean grounded(String input,String output){
        if(input.equals(output))return true;
        if(output.isBlank()||output.length()>500||output.contains("***")||output.contains("〔")
                ||!signals(input).equals(signals(output)))return false;
        String compact=input.replaceAll("\\s+","");
        for(var m:WORD.matcher(output).results().toList()){
            String w=m.group();
            if(w.equals("입니다")||compact.contains(w))continue;
            String root=w.replaceFirst("(했습니다|하였습니다|됐습니다|되었습니다|입니다|합니다|됩니다|이며|했고|하고|하며|되어|으로|에서|이다|했다|됐다|한다|과|와|을|를|은|는|이|가|에|의|로)$","");
            if(root.isBlank()||!compact.contains(root))return false;
        }
        return output.chars().anyMatch(Character::isLetterOrDigit);
    }
    private static final Pattern PREFIX=Pattern.compile("^(?:[-*]\\s+)?(?:\\[([0-9, ]+)\\]|([0-9, ]+))$");
    private static final Pattern MEASURE=Pattern.compile("(?<![0-9.])[0-9]+(?:[.][0-9]+)?(?:%|MD|건|명|시간)");
    private static boolean varying(List<Row> rows,Row current){
        String key=MEASURE.matcher(current.text()).replaceAll("#");
        return !key.equals(current.text()) && rows.stream().anyMatch(r->r.section().equals(current.section())
            && !r.text().equals(current.text()) && MEASURE.matcher(r.text()).replaceAll("#").equals(key));
    }
    private record Row(String section,String text,Set<Integer> refs){}
    public static Result render(Kind kind,List<Source> notes,List<Fact> facts,String raw){
        return render(kind,notes,facts,raw,null,List.of());
    }
    private static Result render(Kind kind,List<Source> notes,List<Fact> facts,String raw,PeriodRisk risk,List<String> picks){
        if(kind==Kind.MEETING)risk=null;
        if(notes.isEmpty()||facts.isEmpty())throw new IllegalArgumentException("EMPTY");
        Map<String,Row> unique=new LinkedHashMap<>();
        Map<Integer,Row> byId=new LinkedHashMap<>();
        for(Fact f:facts){
            if(f.source()<1||f.source()>notes.size())throw new IllegalArgumentException("SOURCE");
            String sec=!f.section().equals("확인 사항")?f.section():
                kind==Kind.MEETING?"주요 논의 내용":"주요 이슈 및 확인 사항";
            String k=sec+"\n"+f.text().strip().replaceAll("\\s+"," ");
            var row=unique.computeIfAbsent(k,key->new Row(sec,f.text(),new TreeSet<>()));
            row.refs.add(f.source());
            byId.put(f.id(),row);
        }
        Set<Row> used=new HashSet<>();
        List<Row> rows=new ArrayList<>();
        List<Integer> accepted=new ArrayList<>();
        Map<Integer,Row> chosen=new HashMap<>();
        int parsed=0,matched=0,rewritten=0;
        if(raw!=null&&raw.length()<=32000)for(String line:raw.split("\\R")){
            String[] parts=line.strip().split("\\|",2);
            if(parts.length!=2||parts[1].contains("|"))continue;
            var prefix=PREFIX.matcher(parts[0].strip());
            if(!prefix.matches())continue;
            parts[0]=prefix.group(1)==null?prefix.group(2):prefix.group(1);
            if(!parts[0].strip().matches("[1-9][0-9]{0,2}(?:\\s*,\\s*[1-9][0-9]{0,2}){0,5}"))continue;
            var ids=Arrays.stream(parts[0].strip().split("\\s*,\\s*")).map(Integer::valueOf).toList();
            parsed++;
            if(ids.stream().distinct().count()!=ids.size())continue;
            var group=ids.stream().map(byId::get).distinct().toList();
            if(group.stream().anyMatch(Objects::isNull)||group.stream().anyMatch(used::contains)
                    ||group.stream().map(Row::section).distinct().count()!=1)continue;
            matched++;
            String input=String.join(" ",group.stream().map(Row::text).toList());
            String sentence=parts[1].strip();
            if(sentence.equals(input+".")||sentence.equals(input+"입니다."))sentence=input;
            if(!grounded(input,sentence))continue;
            // A rewritten long single fact must actually be shorter. Exact copies are
            // preserved as evidence rather than counted as rewritten.
            if(group.size()==1&&input.length()>30&&!input.equals(sentence)&&sentence.length()>=input.length())continue;
            if(!input.equals(sentence)&&sentence.replaceAll("[^가-힣A-Za-z0-9]","").length()<2)continue;
            if(!input.equals(sentence)&&input.matches(".*(금지|불가능|거절|취소|미승인|미해결|보류|중단|제외|실패|오류|누락|아직|아니|않|못|없).*"))continue;
            if(group.stream().anyMatch(row->fixed(row.section(),row.text()))
                    && (group.size()!=1 || !input.equals(sentence)))continue;
            if(MEASURE.matcher(input).find()&&!input.equals(sentence))continue;
            if(!input.equals(sentence) && input.matches(".*(미확정|미완료|불가|보류|취소|미정|반려|없음|않음|아님).*")
                    && !sentence.equals(input+"이다."))continue;
            if(group.size()>1 && group.stream().anyMatch(r->!signals(r.text()).isEmpty())
                    && !input.equals(sentence))continue;
            String sec=group.get(0).section();
            if(sec.equals("참석자")||sec.equals("결정 사항")||sec.equals("후속 조치")
                    ||input.contains("담당자")||input.contains("담당:")){
                if(!input.equals(sentence))continue;
            }
            Set<Integer> refs=new TreeSet<>();
            group.forEach(r->refs.addAll(r.refs));
            rows.add(new Row(sec,sentence,refs));
            if(!input.replaceAll("[\\s.,!?]","").equals(sentence.replaceAll("[\\s.,!?]","")))rewritten++;
            for(int id:ids)chosen.put(id,rows.get(rows.size()-1));
            used.addAll(group);accepted.addAll(ids);
        }
        boolean allCovered=used.size()==unique.size();
        for(Row r:unique.values())if(!used.contains(r))rows.add(r);
        List<String> headings=switch(kind){
            case RISK -> throw new IllegalArgumentException("RISK");
            case MEETING -> List.of("회의 정보","참석자","안건","주요 논의 내용","결정 사항","후속 조치","다음 회의");
            case PROGRESS -> List.of("주요 수행 실적","주요 이슈 및 확인 사항","향후 추진 계획","도움 필요","입력 요약");
            case WEEKLY -> List.of("금주 실적","주요 이슈 및 확인 사항","차주 계획","도움 필요","입력 요약");
        };
        StringBuilder out=new StringBuilder();
        List<Row> focus=new ArrayList<>();
        List<String> signals=new ArrayList<>();
        String failure="RISK_ABSENT";
        if(risk!=null&&risk.available()&&picks!=null&&!picks.isEmpty()){
            var allowed=risk.lines();
            if(picks.size()>3||new HashSet<>(picks).size()!=picks.size()||
                picks.stream().anyMatch(id->id==null||!allowed.containsKey(id)))failure="RISK_INVALID";
            else{
                // The model returns highlights in priority order. Never link a rejected sentence.
                accepted.stream().map(chosen::get).distinct().forEach(focus::add);
                if(!focus.isEmpty())picks.forEach(id->signals.add(allowed.get(id)));
            }
        }
        boolean combined=!focus.isEmpty();
        if(!combined&&risk!=null&&risk.available())signals.addAll(risk.lines().values());
        if(risk!=null&&risk.available()){
            var allowed=risk.lines();
            for(String id:risk.active()){
                String signal=allowed.get(id);
                if(!signals.contains(signal))signals.add(signal);
            }
        }
        if(kind!=Kind.MEETING){
            out.append(kind==Kind.WEEKLY?"## 금주 진행 현황\n":"## 누적 진행 현황\n");
            boolean different=rows.stream().anyMatch(r->varying(rows,r));
            if(different)out.append("- 자료별 수치가 달라 확인이 필요합니다. 아래 출처별 값을 확인하세요.\n");
            var overview=combined?focus:rows;
            Set<Row> picked=new LinkedHashSet<>();
            // Keep one item per section and cover both origins when there is eligible evidence.
            for(String h:headings){
                var options=overview.stream().filter(r->r.section.equals(h)&&!varying(rows,r)).toList();
                options.stream().filter(r->r.text.contains("필요")&&r.text.contains("가용")&&MEASURE.matcher(r.text).find())
                    .findFirst().or(()->options.stream().findFirst()).ifPresent(picked::add);
            }
            for(boolean personal:List.of(true,false)){
                if(picked.stream().noneMatch(r->r.refs.stream().anyMatch(i->notes.get(i-1).personal()==personal)))
                    overview.stream().filter(r->!varying(rows,r)&&r.refs.stream().anyMatch(i->notes.get(i-1).personal()==personal))
                        .findFirst().ifPresent(picked::add);
            }
            for(String h:headings)for(Row r:picked)if(r.section.equals(h)){
                out.append("- ").append(plain(r.text));
                if(notes.size()>1)out.append(" 〔자료 ").append(String.join(", 자료 ",r.refs.stream().map(Object::toString).toList())).append("〕");
                out.append('\n');
            }
            if(risk!=null){
                if(!risk.available())out.append("- 해당 기간에 저장된 AI 리스크 분석 결과가 없습니다.\n");
                else {
                    out.append("- ").append(risk.days().get(risk.days().size()-1).date()).append(" 기준 AI 리스크\n");
                    for(String signal:signals)out.append("- 리스크 요약 · ").append(PeriodRisk.headline(signal)).append('\n');
                }
            }
            out.append('\n');
        }
        for(String h:headings){
            if(Set.of("입력 요약","도움 필요","회의 정보","다음 회의").contains(h)
                    && rows.stream().noneMatch(row->row.section().equals(h)))continue;
            out.append("## ").append(h).append('\n');
            int start=out.length();
            for(Row r:rows)if(r.section.equals(h)){
                out.append("- ").append(plain(r.text));
                if(notes.size()>1)out.append(" 〔자료 ").append(String.join(", 자료 ",r.refs.stream().map(Object::toString).toList())).append("〕");
                out.append('\n');
            }
            if(start==out.length())out.append("- 참조 자료에 기록된 내용 없음\n");
            out.append('\n');
        }
        if(risk!=null)out.append(risk.detail());
        out.append("## 참조 자료\n");
        for(int i=0;i<notes.size();i++){
            Source n=notes.get(i);
            out.append("- 자료 ").append(i+1).append(" · ").append(n.personal()?"작성자의 개인 노트":plain(n.title()))
                .append(" · ").append(n.date()).append('\n');
        }
        String reason=!accepted.isEmpty()?(allCovered?"FULL":"PARTIAL"):
            raw==null||raw.isBlank()?"NO_RESPONSE":raw.length()>32000?"TOO_LONG":
            parsed==0?"FORMAT":matched==0?"REFERENCE":"GROUNDING";
        boolean focusMissing=risk!=null&&risk.available()&&!combined&&!accepted.isEmpty();
        return new Result(out.toString(),!accepted.isEmpty()&&!focusMissing,List.copyOf(accepted),
            focusMissing?failure:reason,rewritten,combined);
    }
    static String plain(String line){
        return line.replaceAll("[\\p{Cc}\\p{Cf}]"," ").replaceAll("〔자료 [0-9]+〕","")
            .replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
            .replace("\\","\\\\").replace("[","\\[").replace("]","\\]").replace("*","\\*").replace("`","\\`");
    }
}
