package org.wonik.coreviaai_be.domain.management.report.notes;

import java.util.*;
import java.util.regex.Pattern;

/** Presentation-only grouping. Labels organize existing statements, never
 * create new facts, change status, or remove original evidence. */
final class ReportReadability {
    private ReportReadability(){}
    private record Category(String name,Pattern pattern){}
    private static Category category(String label,String words){return new Category(label,Pattern.compile(words,Pattern.CASE_INSENSITIVE));}
    private static final List<Category> CATEGORIES=List.of(
        category("일정·인력·공수","일정|마감(?=일| 기한|$)|공수|인력|담당자 배정|재배분|기한|근무"),
        category("권한·보안·승인","권한|보안|인증서|계정|접근|감사|승인|인증"),
        category("데이터·연동","데이터|코드|매핑|연동|전문|이관|정합|수신|송수신|마스터|배치"),
        category("개발·시스템 기능","API|개발|시스템|서비스|화면|기능|모듈|인터페이스|단말기|스캔"),
        category("구매·발주·거래처","발주|공급사|거래처|구매"),
        category("입출고·물류","입고|출고|창고|반품|송장|배송|물류|운송"),
        category("재고·품목·정산","재고|품목|정산|수량 변환"),
        category("생산·업무 프로세스","생산|공정|업무 프로세스"),
        category("검증·품질","검수|검증|테스트|품질|오류|결함|점검|회귀|오차"),
        category("운영·교육·문서","운영|교육|안내서|매뉴얼|문서|인수인계|백업|복구|장애|배포")
    );
    private static final String OTHER="기타 업무";
    private static final Set<String> HEADINGS=Set.of("이번 주 실적","누적 실적","다음 주 계획","향후 계획","이슈·리스크","논의 내용","결정 사항","할 일","도움 필요");
    private static final Pattern REF=Pattern.compile("〔자료 [0-9]+(?:, 자료 [0-9]+)*〕");
    private static final Pattern SUB=Pattern.compile("^### [1-9][0-9]*\\. (.+)$");
    static boolean generatedSubheading(String line){
        var m=SUB.matcher(line);
        return m.matches()&&(m.group(1).startsWith("안건 · ")||OTHER.equals(m.group(1))||CATEGORIES.stream().anyMatch(c->c.name().equals(m.group(1))));
    }
    private static String topic(String text){
        String clean=REF.matcher(text).replaceAll("");
        // Strip only recognized introductory clauses for classification, not display.
        clean=clean.replaceFirst("^.*?위해 미리 준비한 ","")
            .replaceFirst("^(?:현장 확인 과정에서|운영팀 실무 검토에서는|검증 기록에는|교육 준비 과정에서는|운영 전환 전에)\\s+","");
        // First substantive mention wins; repeated generic words do not overpower the topic.
        int first=Integer.MAX_VALUE;
        String choice=OTHER;
        for(var c:CATEGORIES){
            var m=c.pattern().matcher(clean);
            if(m.find()&&m.start()<first){first=m.start();choice=c.name();}
        }
        return choice;
    }
    private static List<String> cells(String line){
        String value=line.strip();
        if(value.startsWith("|"))value=value.substring(1);
        if(value.endsWith("|")&&!value.endsWith("\\|"))value=value.substring(0,value.length()-1);
        return Arrays.stream(value.split("(?<!\\\\)\\|",-1)).map(String::strip).toList();
    }
    private static boolean missing(String value){return value.isBlank()||value.equals("—")||value.equals("-");}
    private static boolean plainRow(String line){
        var c=cells(line);
        return c.size()>1&&c.subList(1,c.size()).stream().allMatch(ReportReadability::missing);
    }
    private static void writeTable(StringBuilder out,String header,String separator,List<String> rows){
        if(rows.isEmpty())return;
        out.append(header).append('\n').append(separator).append('\n');
        rows.forEach(r->out.append(r).append('\n'));
        out.append('\n');
    }
    private static boolean statusOnly(String line){
        var c=cells(line);
        return c.size()==4&&missing(c.get(1))&&!missing(c.get(2))&&missing(c.get(3));
    }
    private static String statusText(List<String> row){
        var m=REF.matcher(row.get(0));
        String suffix=m.find()?m.group():"";
        String name=REF.matcher(row.get(0)).replaceAll("").strip();
        return name+" "+row.get(2)+(suffix.isEmpty()?"":" "+suffix);
    }
    static void bullets(StringBuilder out,List<String> items){
        var concise=ReportSynthesis.composeNested(items);
        concise.forEach(r->out.append("- ").append(r).append('\n'));
        if(!concise.isEmpty())out.append('\n');
    }
    // Merge only records for the same literal task with no other populated
    // cells. Distinct values stay visible with their own references.
    private static void progressTable(StringBuilder out,String header,String separator,List<String> rows){
        if(rows.isEmpty())return;
        if(!rows.stream().map(ReportReadability::cells).allMatch(c->c.size()==4
                &&c.get(1).matches("[0-9]+(?:[.][0-9]+)?%")&&missing(c.get(2))&&missing(c.get(3)))){
            writeTable(out,header,separator,rows);return;
        }
        Map<String,List<String>> byTask=new LinkedHashMap<>();
        for(String row:rows){
            var c=cells(row);
            String name=REF.matcher(c.get(0)).replaceAll("").strip();
            var m=REF.matcher(c.get(0));
            String value=c.get(1)+(m.find()?" "+m.group():"");
            byTask.computeIfAbsent(name,k->new ArrayList<>()).add(value);
        }
        boolean conflicts=byTask.values().stream().anyMatch(v->v.stream().map(x->REF.matcher(x).replaceAll("").strip()).distinct().count()>1);
        out.append(conflicts?"| 업무 | 기록된 진척률 | 확인 사항 |\n| --- | --- | --- |\n":"| 업무 | 기록된 진척률 |\n| --- | --- |\n");
        byTask.forEach((name,values)->{
            boolean different=values.stream().map(x->REF.matcher(x).replaceAll("").strip()).distinct().count()>1;
            out.append("| ").append(name).append(" | ").append(String.join(" / ",new LinkedHashSet<>(values))).append(" |");
            if(conflicts)out.append(different?" 수치가 달라 확인 필요 |":" — |");
            out.append('\n');
        });
        out.append('\n');
    }
    private static String groupTopic(String text,List<String> agenda){
        String clean=REF.matcher(text).replaceAll("").strip();
        var matches=agenda.stream().map(a->REF.matcher(a).replaceAll("").strip())
            .filter(a->a.length()>=2&&a.length()<=80&&!a.contains(" = ")&&clean.contains(a))
            .distinct().toList();
        // Only explicitly mentioned agenda titles can establish a link.
        // Otherwise use the ordinary subject grouping, not a guessed agenda.
        return matches.size()==1?"안건 · "+matches.get(0):topic(text);
    }
    private static void group(StringBuilder out,List<String> lines,String header,String separator,List<String> agenda){
        Map<String,List<String>> buckets=new LinkedHashMap<>();
        for(String line:lines){
            String text=header==null?line.replaceFirst("^- ",""):cells(line).get(0);
            buckets.computeIfAbsent(groupTopic(ReportSynthesis.shorten(text),agenda),ignored->new ArrayList<>()).add(line);
        }
        int index=1;
        var ordered=new ArrayList<>(buckets.entrySet());
        if(!agenda.isEmpty()){
            var keys=agenda.stream().map(a->"안건 · "+REF.matcher(a).replaceAll("").strip()).toList();
            ordered.sort(Comparator.comparingInt(e->{int n=keys.indexOf(e.getKey());return n<0?Integer.MAX_VALUE:n;}));
        }
        for(var entry:ordered){
            if((buckets.size()>1&&lines.size()>=2)||entry.getKey().startsWith("안건 · "))out.append("### ").append(index++).append(". ").append(entry.getKey()).append("\n\n");
            if(header==null){
                bullets(out,entry.getValue().stream().map(r->r.substring(2))
                    .sorted(Comparator.comparingInt(r->r.matches(".*(미확정|보류|대기|미결|미완료|불가).*")?0:1)).toList());
            }else{
                boolean progress=cells(header).equals(List.of("업무","진척률","상태","비고"));
                var structured=entry.getValue().stream().filter(r->!plainRow(r)&&!(progress&&statusOnly(r))).toList();
                var narrative=entry.getValue().stream().filter(r->plainRow(r)||(progress&&statusOnly(r))).toList();
                if(progress)progressTable(out,header,separator,structured);
                else writeTable(out,header,separator,structured);
                bullets(out,narrative.stream().map(r->progress&&statusOnly(r)?statusText(cells(r)):cells(r).get(0)).toList());
            }
        }
    }
    private static String organizeSection(String heading,String body,List<String> agenda){
        if(!HEADINGS.contains(heading))return body;
        String stripped=body.strip();
        if(stripped.isBlank())return body;
        var lines=Arrays.asList(stripped.split("\\R"));
        // Only transform a simple single table or bullet list. Keep mixed/expired
        // deadline blocks unchanged; they have independent semantics.
        if(lines.size()>=3&&lines.get(0).startsWith("|")&&lines.get(1).startsWith("|")
                &&lines.stream().allMatch(x->x.startsWith("|"))
                &&cells(lines.get(1)).stream().allMatch(x->x.matches(":?-{3,}:?"))){
            // Do not manufacture empty bullet rows from the template placeholder.
            if(lines.size()==3&&cells(lines.get(2)).get(0).equals("미기재")
                    &&plainRow(lines.get(2)))return "\n미기재\n\n";
            int width=cells(lines.get(0)).size();
            if(lines.stream().anyMatch(x->cells(x).size()!=width)||cells(lines.get(0)).contains("기록된 진척률"))return body;
            StringBuilder result=new StringBuilder("\n");
            group(result,lines.subList(2,lines.size()),lines.get(0),lines.get(1),agenda);
            return result.toString();
        }
        if(lines.size()>=1&&lines.stream().allMatch(x->x.startsWith("- "))&&lines.stream().noneMatch(x->x.startsWith("- **"))){
            StringBuilder result=new StringBuilder("\n");
            group(result,lines,null,null,agenda);
            return result.toString();
        }
        return body;
    }
    static String organize(String body){return organize(body,List.of());}
    static String organize(String body,List<String> agenda){
        var m=Pattern.compile("(?m)^## ([^\\r\\n]+)\\R").matcher(body);
        var heads=new ArrayList<String>();var starts=new ArrayList<Integer>();var ends=new ArrayList<Integer>();
        while(m.find()){heads.add(m.group(1));starts.add(m.start());ends.add(m.end());}
        if(heads.isEmpty())return body;
        StringBuilder out=new StringBuilder(body.substring(0,starts.get(0)));
        for(int i=0;i<heads.size();i++){
            int next=i+1<heads.size()?starts.get(i+1):body.length();
            out.append(body,starts.get(i),ends.get(i));
            out.append(organizeSection(heads.get(i),body.substring(ends.get(i),next),agenda));
        }
        return out.toString();
    }
}
