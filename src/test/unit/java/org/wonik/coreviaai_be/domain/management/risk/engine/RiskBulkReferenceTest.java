package org.wonik.coreviaai_be.domain.management.risk.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskEngine;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.*;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.*;

public class RiskBulkReferenceTest {
    static final long SEED = 20261217L;
    static final int CASES = 1000;
    static final LocalDate BASE = LocalDate.of(2026, 12, 9);
    static final String[] TYPES = {"NORMAL", "OVERDUE", "SHORTAGE", "PROGRESS_BEHIND",
        "SHARED_PERSON", "CHAIN", "FORK_JOIN", "CUSTOM_PERIOD", "MULTI_ASSIGNEE", "CROSS_PROJECT"};
    static int checks, mismatch, jobs, people, failedProjects;
    static final Map<String,Integer> delayStates = new TreeMap<>(), impactStates = new TreeMap<>(),
        loadStates = new TreeMap<>();
    static final int[] passed = new int[10];
    static final List<String> errors = new ArrayList<>();
    static final List<String> csv = new ArrayList<>();

    // Independent reference representation: integer business-day index (base day = 0).
    record Job(int id, int start, int end, BigDecimal md, int progress, Set<Long> owners) {
        BigDecimal remaining() { return md.multiply(BigDecimal.valueOf(100-progress)).movePointLeft(2); }
        TaskInput asTask(int project) {
            return new TaskInput(id, project, owners, date(start), date(end), md, progress, progress == 100);
        }
    }
    record Edge(int from,int to) {}
    record Mile(int task,int target) {}
    record Case(List<Job> jobs,List<Job> external,List<Edge> edges,List<Mile> miles,
                int end,int from,int to) {}

    @org.junit.jupiter.api.Test
    void verifiesOneThousandGeneratedProjects() throws IOException {
        checks = mismatch = jobs = people = failedProjects = 0;
        delayStates.clear(); impactStates.clear(); loadStates.clear();
        Arrays.fill(passed, 0); errors.clear(); csv.clear();
        var output = Path.of("build", "reports", "risk-three-projects", "risk-bulk-results.csv");
        Files.createDirectories(output.getParent());
        main(new String[]{output.toString()});
    }

    public static void main(String[] args) throws IOException {
        csv.add("case_id,type,task_count,person_count,analysis_start,analysis_end,planned_end,expected_end_reference,expected_end_engine,delay_days_reference,delay_days_engine,score_reference,score_engine,checks,mismatches,status");
        Random random = new Random(SEED);
        long start = System.nanoTime();
        for (int i=0;i<CASES;i++) {
            int before = mismatch, type = i / 100;
            int checkStart=checks;
            Case c = generate(random,type);
            try { verify(i,c,before,checkStart); }
            catch (RuntimeException ex) { fail(i,"exception", "none",ex.toString()); csv.add((i+1)+","+TYPES[type]+",,,,,,,,,,,,,"+(mismatch-before)+",ERROR"); }
            if (mismatch == before) passed[type]++; else failedProjects++;
        }
        System.out.println("SEED="+SEED);
        for (int i=0;i<TYPES.length;i++) System.out.printf("%s: %d/100%n",TYPES[i],passed[i]);
        System.out.printf("PROJECTS=%d TASKS=%d PERSON_RESULTS=%d ASSERTIONS=%d%n",CASES,jobs,people,checks);
        System.out.println("DELAY_STATES="+delayStates);
        System.out.println("IMPACT_STATES="+impactStates);
        System.out.println("LOAD_STATES="+loadStates);
        System.out.printf("FAILED_PROJECTS=%d FAILED_ASSERTIONS=%d ELAPSED_MS=%d%n",
            failedProjects,mismatch,(System.nanoTime()-start)/1_000_000);
        for (String e: errors) System.out.println(e);
        if(args.length>0) { Files.write(Path.of(args[0]),csv); System.out.println("CSV="+args[0]); }
        if (mismatch>0) throw new AssertionError("Bulk reference mismatches: "+mismatch);
    }

    static int rand(Random r,int lo,int hi) { return lo+r.nextInt(hi-lo+1); }
    static Case generate(Random r,int type) {
        int n=rand(r,4,12), from=1,to=5;
        if(type==7) { from=rand(r,1,5); to=from+rand(r,0,14); }
        List<Job> a=new ArrayList<>(), external=new ArrayList<>();
        List<Edge> edges=new ArrayList<>();
        List<Mile> miles=new ArrayList<>();
        int s=-4;
        for(int j=0;j<n;j++) {
            int len=rand(r,1,8), progress=5*rand(r,0,20);
            s+=rand(r,0,2);
            int st=s, end=st+len-1;
            BigDecimal md=BigDecimal.valueOf(rand(r,1,48),1);
            Set<Long> owners=Set.of((long) j+1);
            switch(type) {
                case 0 -> { st=rand(r,1,8); end=st+len-1; progress=0; md=BigDecimal.valueOf(rand(r,1,len)); }
                case 1 -> { end=-rand(r,1,7); st=end-len+1; progress=5*rand(r,0,19); }
                case 2 -> { st=rand(r,1,4); end=st+len-1; progress=0; md=BigDecimal.valueOf(len+rand(r,1,8)); }
                case 3 -> { st=-rand(r,1,4); end=rand(r,2,8); progress=0; md=BigDecimal.ONE; }
                case 4,7,9 -> owners=Set.of((long)(j%3+1));
                case 8 -> owners=Set.of(1L+(j%3),4L+(j%2));
                default -> {}
            }
            a.add(new Job(j+1,st,end,md,progress,owners));
        }
        if(type==5) for(int j=0;j<n-1;j++) edges.add(new Edge(j,j+1));
        if(type==6) {
            for(int j=1;j<n-1;j++) { edges.add(new Edge(0,j)); edges.add(new Edge(j,n-1)); }
        }
        if(type==9) for(int j=0;j<6;j++) {
            int st=rand(r,-6,6);
            external.add(new Job(100+j,st,st+rand(r,0,8),
                BigDecimal.valueOf(rand(r,1,100),1),5*rand(r,0,20),Set.of(1L+j%3)));
        }
        int end=a.stream().mapToInt(Job::end).max().orElseThrow()+rand(r,0,4);
        int m1=rand(r,0,n-1),m2=rand(r,0,n-1);
        miles.add(new Mile(m1,a.get(m1).end()));
        miles.add(new Mile(m2,a.get(m2).end()+rand(r,0,2)));
        return new Case(a,external,edges,miles,end,from,to);
    }

    // Date conversion implemented without calling the production workday calendar.
    static LocalDate date(int idx) {
        LocalDate d=BASE;
        int direction=idx<0?-1:1;
        for(int left=Math.abs(idx);left>0;) {
            d=d.plusDays(direction);
            if(d.getDayOfWeek().getValue()<=5) left--;
        }
        return d;
    }
    static int positive(int x) { return Math.max(0,x); }
    static BigDecimal round(BigDecimal x,int scale) { return x.setScale(scale,RoundingMode.HALF_UP); }
    static double clamp(double x) { return Math.max(0,Math.min(1,x)); }
    static double number(BigDecimal x) { return x.doubleValue(); }
    static BigDecimal num(int x) { return BigDecimal.valueOf(x); }
    static boolean shares(Job a,Job b) { return !Collections.disjoint(a.owners(),b.owners()); }
    static boolean earlier(Job a,Job b) {
        return a.start()<b.start() || (a.start()==b.start() && a.id()<b.id());
    }

    static void verify(int caseId,Case c,int mismatchStart,int checkStart) {
        List<Job> a=c.jobs(); int n=a.size();
        Set<Long> owners=new TreeSet<>();
        for(Job j:a) owners.addAll(j.owners());
        List<TaskInput> tasks=a.stream().map(j->j.asTask(1)).toList();
        List<TaskInput> all=new ArrayList<>(tasks);
        c.external().forEach(j->all.add(j.asTask(2)));
        List<DependencyInput> deps=c.edges().stream().map(e->new DependencyInput(a.get(e.from()).id(),a.get(e.to()).id())).toList();
        List<MilestoneInput> milestones=new ArrayList<>();
        for(int k=0;k<c.miles().size();k++) {
            Mile m=c.miles().get(k);
            milestones.add(new MilestoneInput(k+1,date(m.target()),Set.of((long)a.get(m.task()).id())));
        }
        RiskResult result=RiskEngine.compute(new RiskInput(1,date(c.end()),BASE,tasks,all,deps,milestones,
            new ApprovedPlan(1,date(c.end()),n,owners.size(),milestones.size()),
            new RiskAnalysisPeriod(date(c.from()),date(c.to()))));
        jobs+=n; people+=owners.size();
        int[] start=new int[n], finish=new int[n], need=new int[n];
        boolean[] done=new boolean[n];
        boolean[][] reach=new boolean[n][n], pred=new boolean[n][n], resources=new boolean[n][n];
        int late=0,risk=0,behind=0;
        for(Edge e:c.edges()) pred[e.from()][e.to()]=reach[e.from()][e.to()]=true;
        // Transitive closure using a matrix (not engine graph utilities).
        for(int k=0;k<n;k++) for(int i=0;i<n;i++) for(int j=0;j<n;j++) reach[i][j]|=reach[i][k]&&reach[k][j];
        for(int i=0;i<n;i++) {
            Job t=a.get(i);
            TaskRiskResult tr=result.tasks().get(i);
            var d=tr.delay();
            String tag="T"+t.id()+" ";
            int days=t.end()-t.start()+1, elapsed=Math.min(days,positive(1-t.start()));
            int available=0, remaining=days-elapsed;
            for(long owner:t.owners()) {
                for(int day=Math.max(1,t.start());day<=t.end();day++) {
                    boolean occupied=false;
                    for(Job o:a) if(earlier(o,t)&&o.owners().contains(owner)&&o.progress()!=100&&o.start()<=day&&o.end()>=day) occupied=true;
                    if(!occupied) available++;
                }
            }
            BigDecimal plan=num(elapsed*100).divide(num(days),2,RoundingMode.HALF_UP);
            BigDecimal diff=num(t.progress()).subtract(plan);
            BigDecimal md=round(t.remaining(),2);
            BigDecimal shortage=md.subtract(num(available));
            BigDecimal ratio=available==0?(md.signum()==0?BigDecimal.ZERO:null):md.multiply(num(100)).divide(num(available),2,RoundingMode.HALF_UP);
            String judgment=t.progress()==100?"COMPLETED": t.end()<0?"DELAY_OCCURRED":
                shortage.signum()>0?"DELAY_RISK":diff.signum()<0?"PROGRESS_BEHIND":"NORMAL";
            if(judgment.equals("DELAY_OCCURRED")) late++;
            if(judgment.equals("DELAY_RISK")) risk++;
            if(judgment.equals("PROGRESS_BEHIND")) behind++;
            delayStates.merge(tr.delayJudgment().name(),1,Integer::sum);
            eq(caseId,tag+"D01",days,d.d01()); eq(caseId,tag+"D02",elapsed,d.d02());
            eq(caseId,tag+"D03",remaining,d.d03()); eq(caseId,tag+"D04",plan,d.d04());
            eq(caseId,tag+"D05",diff,d.d05()); eq(caseId,tag+"D06",round(t.md().subtract(t.remaining()),2),d.d06());
            eq(caseId,tag+"D07",md,d.d07()); eq(caseId,tag+"D08",num(available),d.d08());
            eq(caseId,tag+"D09",shortage,d.d09()); eq(caseId,tag+"D10",ratio,d.d10());
            eq(caseId,tag+"D11",positive(-t.end()),d.d11());
            eq(caseId,tag+"zeroCapacity",ratio==null,d.zeroCapacity());
            eq(caseId,tag+"delay",judgment,tr.delayJudgment().name());
            need[i]=md.divide(num(Math.max(1,t.owners().size())),0,RoundingMode.CEILING).intValueExact();
            for(int j=0;j<n;j++) if(earlier(a.get(j),t)&&shares(a.get(j),t)) resources[j][i]=true;
        }
        // Only immediate previous work per owner is a scheduling constraint.
        for(int i=0;i<n;i++) {
            Arrays.fill(done,false);
            for(long owner:a.get(i).owners()) {
                int prev=-1;
                for(int j=0;j<n;j++) if(a.get(j).owners().contains(owner)&&earlier(a.get(j),a.get(i))
                    &&(prev<0||earlier(a.get(prev),a.get(j)))) prev=j;
                if(prev>=0) done[prev]=true;
            }
            for(int j=0;j<n;j++) resources[j][i]=done[j];
        }
        Arrays.fill(done,false);
        // Resolve work in independent business-day coordinates.
        for(int count=0;count<n;count++) {
            int chosen=-1;
            for(int i=0;i<n;i++) if(!done[i]) {
                boolean ready=true;
                for(int j=0;j<n;j++) if((pred[j][i]||resources[j][i])&&!done[j]) ready=false;
                if(ready) {chosen=i;break;}
            }
            if(chosen<0) throw new IllegalArgumentException("reference cycle");
            int i=chosen; start[i]=Math.max(1,a.get(i).start());
            for(int j=0;j<n;j++) if(pred[j][i]||resources[j][i]) start[i]=Math.max(start[i],finish[j]+1);
            finish[i]=need[i]==0?0:start[i]+need[i]-1; done[i]=true;
        }
        Set<Integer> affected=new HashSet<>(), lateM=new HashSet<>();
        for(int i=0;i<n;i++) {
            Job t=a.get(i); var tr=result.tasks().get(i); var v=tr.impact();
            String tag="T"+t.id()+" ";
            int i03=positive(finish[i]-t.end()), incoming=0, successors=0, pathEnd=finish[i], mCount=0;
            for(int j=0;j<n;j++) {
                if(pred[j][i]) incoming=Math.max(incoming,positive(finish[j]-a.get(j).end()-positive(t.start()-a.get(j).end()-1)));
                if(reach[i][j]) {
                    if(finish[j]>a.get(j).end()||start[j]>a.get(j).start()) { successors++; affected.add(j); }
                    pathEnd=Math.max(pathEnd,finish[j]);
                }
            }
            for(int j=0;j<c.miles().size();j++) {
                Mile m=c.miles().get(j);
                if(finish[m.task()]>m.target()&&(m.task()==i||reach[i][m.task()])) {mCount++;lateM.add(j);}
            }
            int over=positive(pathEnd-c.end()),self=positive(i03-incoming);
            String impact=over>0?"PROJECT_END":mCount>0?"MILESTONE":successors>0?"SUCCESSOR":"NONE";
            String cause=self>0?"SELF_DELAY":i03>0?"PREDECESSOR_DELAY":"NO_DELAY";
            impactStates.merge(tr.impactStatus().name(),1,Integer::sum);
            eq(caseId,tag+"I01",need[i],v.i01()); eq(caseId,tag+"I02",date(finish[i]),v.i02());
            eq(caseId,tag+"I03",i03,v.i03()); eq(caseId,tag+"I05",incoming,v.i05Inbound());
            eq(caseId,tag+"I06",successors,v.i06()); eq(caseId,tag+"I07",mCount,v.i07());
            eq(caseId,tag+"I12",over,v.i12()); eq(caseId,tag+"I14",self,v.i14());
            eq(caseId,tag+"impact",impact,tr.impactStatus().name()); eq(caseId,tag+"cause",cause,tr.impactCause().name());
        }
        List<Job> workload=new ArrayList<>(a); workload.addAll(c.external());
        int overloaded=0; double peak=0;
        int capacity=c.to()-c.from()+1;
        for(PersonLoadResult p:result.persons()) {
            BigDecimal demand=BigDecimal.ZERO;
            for(Job job:workload) if(job.owners().contains(p.personId())&&job.progress()!=100) {
                int st=Math.max(1,job.start()), count=positive(job.end()-st+1);
                int overlap=positive(Math.min(c.to(),job.end())-Math.max(c.from(),st)+1);
                BigDecimal rem=job.md().divide(num(job.owners().size()),6,RoundingMode.HALF_UP)
                    .multiply(num(100-job.progress())).movePointLeft(2).setScale(4,RoundingMode.HALF_UP);
                demand=demand.add(count==0?(c.from()==1?rem:BigDecimal.ZERO):
                    rem.multiply(num(overlap)).divide(num(count),4,RoundingMode.HALF_UP));
            }
            BigDecimal needMd=round(demand,2), excess=round(demand.subtract(num(capacity)),2);
            BigDecimal percent=demand.multiply(num(100)).divide(num(capacity),2,RoundingMode.HALF_UP);
            String tag="P"+p.personId()+" ", state=excess.signum()>0?"OVERLOAD_RISK":"NORMAL";
            if(excess.signum()>0) overloaded++;
            peak=Math.max(peak,number(percent));
            loadStates.merge(p.judgment().name(),1,Integer::sum);
            eq(caseId,tag+"W01",needMd,p.w01()); eq(caseId,tag+"W02",num(capacity),p.w02());
            eq(caseId,tag+"W03",excess,p.w03()); eq(caseId,tag+"W04",percent,p.w04());
            eq(caseId,tag+"load",state,p.judgment().name());
        }
        int end=Arrays.stream(finish).max().orElseThrow(), over=positive(end-c.end());
        eq(caseId,"projectEnd",date(end),result.projectExpectedEnd()); eq(caseId,"projectDelay",over,result.projectDelayDays());
        var score=result.scoreBasis();
        eq(caseId,"affectedSuccessors",affected.size(),score.affectedSuccessors());
        eq(caseId,"lateMilestones",lateM.size(),score.lateMilestones());
        double d=30*clamp((late+.7*risk+.3*behind)/n), w=15*clamp((double)overloaded/owners.size())+10*clamp((peak-100)/50);
        double impact=new int[]{0,10,15,20,25}[Math.min(over,4)]+10*clamp((double)lateM.size()/c.miles().size())+10*clamp((double)affected.size()/n);
        near(caseId,"delayScore",d,score.delayPoints()); near(caseId,"loadScore",w,score.loadPoints());
        near(caseId,"impactScore",impact,score.impactPoints()); near(caseId,"totalScore",d+w+impact,score.total());
        // Separate reference display value. The reference numeric tolerance is 1e-8.
        // Exact half-point boundary behavior is covered by RiskScoreCalculatorTest.
        int expectedDisplay = BigDecimal.valueOf(d+w+impact).setScale(8,RoundingMode.HALF_UP)
                .setScale(0,RoundingMode.HALF_UP).intValueExact();
        eq(caseId,"displayScore",expectedDisplay,
                org.wonik.coreviaai_be.domain.management.risk.engine.calc.RiskScoreCalculator.displayScore(score.total()));
        csv.add(String.join(",",String.valueOf(caseId+1),TYPES[caseId/100],String.valueOf(n),
            String.valueOf(owners.size()),date(c.from()).toString(),date(c.to()).toString(),
            date(c.end()).toString(),date(end).toString(),result.projectExpectedEnd().toString(),
            String.valueOf(over),String.valueOf(result.projectDelayDays()),
            String.format(Locale.ROOT,"%.8f",d+w+impact),round(score.total(),8).toPlainString(),
            String.valueOf(checks-checkStart),String.valueOf(mismatch-mismatchStart),
            mismatch==mismatchStart?"PASS":"FAIL"));
    }

    static void eq(int id,String label,Object expected,Object actual) {
        checks++;
        boolean same=expected instanceof BigDecimal a&&actual instanceof BigDecimal b?a.compareTo(b)==0:Objects.equals(expected,actual);
        if(!same) fail(id,label,expected,actual);
    }
    static void near(int id,String label,double expected,BigDecimal actual) {
        checks++;
        if(Math.abs(expected-number(actual))>1e-8) fail(id,label,expected,actual);
    }
    static void fail(int id,String label,Object expected,Object actual) {
        mismatch++;
        if(errors.size()<30) errors.add("CASE="+(id+1)+" "+TYPES[id/100]+" "+label+" expected="+expected+" actual="+actual);
    }
}
