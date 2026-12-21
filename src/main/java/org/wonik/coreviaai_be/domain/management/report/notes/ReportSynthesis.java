package org.wonik.coreviaai_be.domain.management.report.notes;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Compositional summary over already verified display facts. No inferred
 * success, causal relationship, owner, deadline, or numerical aggregate.
 * Unknown language is kept rather than guessed at. References stay attached
 * to each object even when the predicate is shared among multiple objects.
 */
final class ReportSynthesis {
    private ReportSynthesis(){}
    private static final Pattern REF=Pattern.compile("〔자료 ([0-9]+(?:, 자료 [0-9]+)*)〕");
    private record Fact(String text,String refs){}
    private static Fact fact(String value){
        var m=REF.matcher(value);
        var refs=new ArrayList<String>();
        while(m.find())refs.add(m.group());
        // Do not strip a reference embedded in a structured statement.
        String clean=value.replaceFirst("\\s*(〔자료 [0-9]+(?:, 자료 [0-9]+)*〕)$","");
        if(refs.size()>1||REF.matcher(clean).find())return new Fact(value,"");
        return new Fact(clean,refs.isEmpty()?"":" "+refs.get(0));
    }
    private static final String SUBJECT="([가-힣A-Za-z0-9][가-힣A-Za-z0-9 /·_-]{0,55}?)";
    private static final Pattern UNSAFE=Pattern.compile("미완료|미확정|보류|실패|불가|않|못|없|제외|조건|경우|이전에|이후에|일부|한정|시범|임시|별도|예정|계획|요청|담당|[0-9]");
    private record Rewrite(Pattern from,String to){}
    private static Rewrite rule(String from,String to){return new Rewrite(Pattern.compile("^"+from+"$"),to);}
    // Explicit sentence forms only: each replacement keeps action, target,
    // status and any stated condition. Never trim arbitrary clauses.
    private static final List<Rewrite> REWRITES=List.of(
        rule("이번 실무 회의에서 현장 작업자에게 전달하기 위해 미리 준비한 "+SUBJECT+" 안내서 배포 완료","$1 안내서 배포 완료"),
        rule("현장 직원이 화면을 쉽게 이해하고 작업 중에 참고할 수 있도록 실제 사용 화면과 안내 문구를 한 문서로 정리하여 교육 장소에서 공유하기 위해 미리 준비한 "+SUBJECT+" 안내서 배포 완료","$1 안내서 배포 완료 (화면·사용 안내 정리)"),
        rule("물류센터 교대 근무자가 단계별 처리 절차를 이해하도록 실무 교육에서 사용할 화면과 설명을 정리하고 운영팀에 전달하기 위해 미리 준비한 "+SUBJECT+" 안내서 배포 완료","$1 안내서 배포 완료 (교대 근무자 교육용)"),
        rule("신규 작업자가 작업 흐름을 익힐 수 있도록 검증 화면을 살펴보고 현업에서 사용하는 용어에 맞춘 안내 문서를 배포하기 위해 미리 준비한 "+SUBJECT+" 안내서 배포 완료","$1 안내서 배포 완료 (신규 작업자용)"),
        rule("현장 실무자가 업무를 수행하면서 참고할 수 있는 화면별 처리 방법과 확인 절차를 한 문서에 모아 교육 담당에게 전달하기 위해 미리 준비한 "+SUBJECT+" 안내서 배포 완료","$1 안내서 배포 완료 (화면별 처리·확인 절차)"),
        rule("현장 확인 과정에서 "+SUBJECT+" 화면의 입력 순서와 원본 기록을 함께 살펴보고 처리 결과가 화면에 표시되는 방식과 기록을 대조함","$1 화면 입력 순서·원본 기록 확인 및 표시 결과 대조"),
        rule("운영팀 실무 검토에서는 "+SUBJECT+" 정리 자료를 바탕으로 기존 작업 절차와 새 화면의 사용 순서를 비교했고 실제 업무 적용에 관한 현업 확인을 요청함","$1 기존 절차·새 화면 사용 순서 비교 및 현업 적용 확인 요청"),
        rule("검증 기록에는 "+SUBJECT+" 관련 화면을 열어 원본 문서에 기재된 정보와 저장된 화면 정보를 비교한 과정 및 발견 사항을 기록함","$1 원본 문서·저장 화면 정보 비교 과정 및 발견 사항 기록"),
        rule("교육 준비 과정에서는 "+SUBJECT+" 처리 절차를 작업자에게 설명할 수 있도록 화면 예시와 현장 작업 순서를 정리하고 후속 확인 항목을 모아 공유함","$1 화면 예시·현장 작업 순서 정리 및 후속 확인 항목 공유"),
        rule("운영 전환 전에 "+SUBJECT+"의 작업 절차와 현업 확인 사항을 다시 확인하기로 논의함[.] 적용 범위는 별도 승인 후 결정할 예정임","$1 운영 전환 전 작업 절차·현업 확인 사항 재확인 논의. 적용 범위는 별도 승인 후 결정 예정"),
        rule(SUBJECT+" 관련 현업 확인 자료의 적용 기준은 아직 확정되지 않았으며 검증 담당자에게 확인 요청","$1 현업 확인 자료 적용 기준 미확정, 검증 담당자 확인 요청"),
        rule(SUBJECT+" 적용 전 확인 항목을 검토하고 검증 결과를 업무 기록에 정리할 예정","$1 적용 전 확인 항목 검토 및 검증 결과 업무 기록 정리 예정")
    );
    static String shorten(String value){
        var f=fact(value);
        for(var r:REWRITES){
            var m=r.from().matcher(f.text());
            if(!m.matches())continue;
            // Never rewrite an ambiguous subject, number or qualifier.
            if(m.group(1).matches(".*[\\p{N}].*"))continue;
            return m.replaceFirst(r.to())+f.refs();
        }
        // General purpose introductions can be removed only via the existing
        // evidence guard, not by fuzzy matching or unconstrained paraphrase.
        return ReportEvidence.overviewSnippet(f.text())+f.refs();
    }
    private static final List<String> PREDICATES=List.of(
        "안내서 배포 완료","검증 완료","테스트 완료","점검 완료","개발 완료","작성 완료","배포 완료",
        "검증 결과 공유","대조 결과 공유","검토 결과 공유",
        "화면 입력 순서·원본 기록 확인 및 표시 결과 대조",
        "기존 절차·새 화면 사용 순서 비교 및 현업 적용 확인 요청",
        "원본 문서·저장 화면 정보 비교 과정 및 발견 사항 기록",
        "화면 예시·현장 작업 순서 정리 및 후속 확인 항목 공유",
        "현업 확인 자료 적용 기준 미확정, 검증 담당자 확인 요청",
        "적용 전 확인 항목 검토 및 검증 결과 업무 기록 정리 예정",
        "운영 전환 전 작업 절차·현업 확인 사항 재확인 논의. 적용 범위는 별도 승인 후 결정 예정",
        "승인 대기","일정 미확정","기준 미확정","검토 예정","재검증 예정"
    );
    private record Shared(String predicate,String subject,String refs,String detail){}
    private static Shared shared(String text){
        var f=fact(text);
        // Parenthesized detail is retained individually, not asserted for the group.
        for(String pred:PREDICATES){
            var m=Pattern.compile("^"+SUBJECT+" "+Pattern.quote(pred)+"(?: \\(([^()]*)\\))?$").matcher(f.text());
            if(m.matches()&&!UNSAFE.matcher(m.group(1)).find()
                    &&!m.group(1).matches(".*(?:및|또는|·| / |,).*")){
                return new Shared(pred,m.group(1),f.refs(),Objects.toString(m.group(2),""));
            }
        }
        var quantified=Pattern.compile("^(.{3,90} [0-9]+(?:[.][0-9]+)?건) 수행$").matcher(f.text());
        if(quantified.matches()&&!UNSAFE.matcher(quantified.group(1).replaceAll("[0-9]+(?:[.][0-9]+)?건$","")).find())
            return new Shared("수행",quantified.group(1),f.refs(),"");
        return null;
    }
    private static String combineRefs(String a,String b){
        var ids=new TreeSet<Integer>();
        for(String text:List.of(a,b)){
            var m=REF.matcher(text);
            while(m.find())for(String v:m.group(1).split(", 자료 "))ids.add(Integer.parseInt(v));
        }
        return ids.isEmpty()?"":" 〔자료 "+String.join(", 자료 ",ids.stream().map(String::valueOf).toList())+"〕";
    }
    static List<String> compose(List<String> items){return compose(items,false);}
    static List<String> composeNested(List<String> items){return compose(items,true);}
    private static String predicateFor(String label){
        return switch(label){
            case "수행 실적" -> "수행";
            case "운영 전환 전 재확인 논의" -> "운영 전환 전 작업 절차·현업 확인 사항 재확인 논의. 적용 범위는 별도 승인 후 결정 예정";
            case "적용 전 확인 계획" -> "적용 전 확인 항목 검토 및 검증 결과 업무 기록 정리 예정";
            case "현업 적용 기준 미확정" -> "현업 확인 자료 적용 기준 미확정, 검증 담당자 확인 요청";
            default -> PREDICATES.contains(label)?label:null;
        };
    }
    static String nestedPredicate(String line){
        var m=Pattern.compile("^- \\*\\*([^*]+):\\*\\*(?: — .*)?$").matcher(line);
        return m.matches()?predicateFor(m.group(1)):null;
    }
    static String restoreNested(String child,String predicate){
        var f=fact(child);
        var m=Pattern.compile("^(.+?) \\(([^()]*)\\)$").matcher(f.text());
        return (m.matches()?m.group(1)+" "+predicate+" ("+m.group(2)+")":f.text()+" "+predicate)+f.refs();
    }
    private static List<String> compose(List<String> items,boolean nested){
        // Exact duplicate after an allowed rewrite: retain every source.
        var unique=new LinkedHashMap<String,String>();
        for(String row:items){
            var f=fact(shorten(row));
            unique.merge(f.text(),f.refs(),ReportSynthesis::combineRefs);
        }
        var groups=new LinkedHashMap<String,List<Shared>>();
        for(var e:unique.entrySet()){
            var s=shared(e.getKey()+e.getValue());
            if(s!=null)groups.computeIfAbsent(s.predicate(),x->new ArrayList<>()).add(s);
        }
        var done=new HashSet<String>();
        var result=new ArrayList<String>();
        for(var e:unique.entrySet()){
            String row=e.getKey()+e.getValue();
            var s=shared(row);
            var members=s==null?List.<Shared>of():groups.get(s.predicate());
            if(members.size()<2){result.add(row);continue;}
            if(!done.add(s.predicate()))continue;
            // Bounded length, each object has its own provenance and qualifier.
            for(int i=0;i<members.size();i+=nested?members.size():4){
                var part=members.subList(i,nested?members.size():Math.min(i+4,members.size()));
                String label=s.predicate();
                String detail="";
                if(label.equals("수행"))label="수행 실적";
                else if(label.startsWith("운영 전환 전 작업 절차")){
                    label="운영 전환 전 재확인 논의";
                    detail=" — 작업 절차와 현업 확인 사항을 재확인하기로 논의했으며, 적용 범위는 별도 승인 후 결정할 예정입니다.";
                }else if(label.startsWith("적용 전 확인 항목")){
                    label="적용 전 확인 계획";
                    detail=" — 확인 항목을 검토하고 검증 결과를 업무 기록에 정리할 예정입니다.";
                }else if(label.startsWith("현업 확인 자료 적용 기준")){
                    label="현업 적용 기준 미확정";
                    detail=" — 검증 담당자에게 확인을 요청했습니다.";
                }
                var children=part.stream().map(p->p.subject()+(p.detail().isEmpty()?"":" ("+p.detail()+")")+p.refs()).toList();
                result.add(nested?"**"+label+":**"+detail+"\n  - "+String.join("\n  - ",children):
                    "**"+label+":** "+String.join(" / ",children)+detail);
            }
        }
        return result;
    }
}
