package org.wonik.coreviaai_be.domain.management.report.notes;

/** Encrypted metrics-column payload, never returned as legacy serverMetrics. */
final class ReportRiskAppendix {
    static final int LIMIT=26000;
    static final String PREFIX="COREVIA_RISK_MARKDOWN_V1\n";
    static final String HEADING="## AI 리스크 분석 결과 상세 (상세 권한 전용)";
    static final String CONCLUSION="### 결론 — 종합 판단 및 후속 조치";
    private ReportRiskAppendix(){}
    static String conclusionOnly(String md){
        if(md==null)return "";
        int start=md.lastIndexOf("\n"+CONCLUSION+"\n");
        if(md.startsWith(CONCLUSION+"\n"))start=0;
        return start<0?"":md.substring(start).strip();
    }
    static boolean stored(String value){return value!=null&&value.startsWith(PREFIX);}
    static String pack(String md){
        if(md==null||md.isBlank())return null;
        if(md.length()>LIMIT)return PREFIX+"상세 결과가 본문 한도를 초과했습니다. 원본 리스크 분석 보고서에서 확인해 주세요.\n";
        return PREFIX+md.strip();
    }
    static String unpack(String value){return stored(value)?value.substring(PREFIX.length()):"";}
    /**
     * Presentation only: keep the saved opinion verbatim, split sentences at
     * punctuation followed by whitespace (not decimals or internal dates).
     * Only recognized conclusion prose is affected.
     */
    static String presentConclusion(String md){
        int at=md.lastIndexOf(CONCLUSION+"\n");
        if(at<0)return md;
        StringBuilder out=new StringBuilder(md.substring(0,at));
        boolean prose=false;
        for(String line:md.substring(at).split("\\R",-1)){
            if(line.matches("^\\*\\*(AI 분석 의견.*|AI 대응안 비교 및 선정 근거|판단 근거|적용 전 확인 조건|3\\. PM 후속 조치)\\*\\*$")){
                prose=true;
                out.append("#### ").append(line.substring(2,line.length()-2)).append('\n');
            }else if(line.matches("^\\*\\*[^*]+\\*\\*$")){
                prose=false;
                out.append("#### ").append(line.substring(2,line.length()-2)).append('\n');
            }else if(line.startsWith("### ")||line.startsWith("## ")){
                prose=false;out.append(line).append('\n');
            }else if(prose&&!line.isBlank()&&!line.startsWith("- ")&&!line.matches("^\\d+[.)] .*")&&!line.startsWith("|")){
                for(String sentence:line.split("(?<=[.!?])\\s+(?=[가-힣A-Za-z])"))
                    out.append("- ").append(sentence).append('\n');
            }else out.append(line).append('\n');
        }
        return out.toString().stripTrailing();
    }
    static String attach(String body,String value){
        if(!stored(value))return body;
        String detail=HEADING+"\n\n"+presentConclusion(unpack(value));
        var references=java.util.regex.Pattern.compile("(?m)^## 참조 자료[ \t]*$").matcher(body);
        if(references.find())return body.substring(0,references.start()).strip()+"\n\n"+detail+"\n\n"+body.substring(references.start()).strip();
        return body.strip()+"\n\n"+detail;
    }
    // The authorized edit UI receives the annex as a read-only logical
    // section. Persist the original encrypted annex, not an echoed editable copy.
    static String without(String body){
        var marker=java.util.regex.Pattern.compile("(?m)^##[ \t]+AI 리스크 분석 결과 상세(?:[ \t]+\\(상세 권한 전용\\))?[ \t]*$").matcher(body);
        if(!marker.find())return body;
        var references=java.util.regex.Pattern.compile("(?m)^## 참조 자료[ \t]*$").matcher(body);
        if(references.find(marker.end()))return body.substring(0,marker.start()).strip()+"\n\n"+body.substring(references.start()).strip();
        return body.substring(0,marker.start()).strip();
    }
}
