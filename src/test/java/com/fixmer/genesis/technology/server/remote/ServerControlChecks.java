package com.fixmer.genesis.technology.server.remote;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

public final class ServerControlChecks {
    private final ManualExecutor worker = new ManualExecutor();
    private final UUID request = UUID.randomUUID();
    private final String run = UUID.randomUUID().toString();
    private final String server = Path.of("owner").toAbsolutePath().toString();
    private final String other = Path.of("other").toAbsolutePath().toString();
    private long time = 1;
    private Map<String,String> state = Map.of("phase", "STOPPED");
    private final ServerControl control = new ServerControl(worker,new ServerControl.Backend() {
        @Override public ServerControl.Observation observe(Path path) {
            return new ServerControl.Observation(state,null);
        }
        @Override public ServerControl.Result run(Path path, ServerControl.Action action, ServerControl.Options options) {
            if(action==ServerControl.Action.REPORT)return new ServerControl.Result("REPORT_SAVED",path.resolve("report.zip"),null);
            return new ServerControl.Result("QUEUED",null,new ServerLocal105.Receipt(request,run,"1",action));
        }
        @Override public void diagnostic(Path path,Exception failure){throw new AssertionError(failure);}
    },()->time);

    public static void main(String[] args) {
        var checks=new ServerControlChecks();
        checks.selectionScopesResults();
        checks.restartTracksExactRequestThroughGenerationChange();
        checks.unansweredCommandBecomesRetryable();
        checkControlsFollowState();
        checks.control.close();
        System.out.println("ServerControl checks passed");
    }

    private void selectionScopesResults() {
        control.poll(server);
        control.poll(other);
        control.poll(server);
        check(worker.tasks.size()==1,"one observation");
        worker.runNext();
        check(control.snapshot().state().get("phase").equals("READING"),"discarded old A in an A-B-A selection");
        control.poll(server);
        worker.runNext();
        check(control.snapshot().view().canStart(),"valid A state");
        submit(ServerControl.Action.REPORT);
        control.poll(other);
        worker.runNext();
        check(control.snapshot().folder().equals(other)&&control.snapshot().report()==null
                && !control.snapshot().working(),"A report did not replace B");
        control.poll(server);
        worker.runNext();
    }

    private void restartTracksExactRequestThroughGenerationChange() {
        submit(ServerControl.Action.RESTART);
        worker.runNext();
        check(control.snapshot().waiting(),"restart is queued");
        check(!control.submit(server,ServerControl.Action.STOP,options(),ignored->{}),"pending command stays serialized");
        publish("RESTARTING","2",request,"ACCEPTED","");
        time+=TimeUnit.SECONDS.toNanos(31);
        publish("RUNNING","2",request,"ACCEPTED","");
        check(control.snapshot().waiting(),"signed acceptance survives the initial timeout");
        publish("RUNNING","2",UUID.randomUUID(),"COMPLETED","");
        check(control.snapshot().waiting(),"an unrelated completion is ignored");
        publish("RUNNING","2",request,"COMPLETED","");
        check(!control.snapshot().busy()&&control.snapshot().result().equals("DONE"),"signed completion");

        submit(ServerControl.Action.STOP);
        worker.runNext();
        publish("RUNNING","2",request,"REJECTED","FOLDER118_BUSY");
        check(!control.snapshot().waiting()&&control.snapshot().result().equals("FOLDER118_BUSY"),"signed rejection");
    }

    private void unansweredCommandBecomesRetryable() {
        submit(ServerControl.Action.RESTART);
        worker.runNext();
        time+=TimeUnit.SECONDS.toNanos(31);
        publish("RUNNING","2",UUID.randomUUID(),"COMPLETED","");
        check(!control.snapshot().waiting()&&control.snapshot().result().equals("SERVER105_ACK_TIMEOUT"),"expiry");
        submit(ServerControl.Action.STOP);
        worker.runNext();
        publish("STOPPED","2",request,"COMPLETED","");
        check(!control.snapshot().busy()&&control.snapshot().result().equals("DONE"),"signed stop");
    }

    private static void checkControlsFollowState() {
        record Case(String phase, boolean selected, boolean busy, boolean working, boolean join,
                    ServerView105.PrimaryAction primary, boolean enabled, boolean more,
                    boolean stop, boolean restart) {}
        var action = ServerView105.PrimaryAction.SELECT;
        var cases = List.of(
                new Case("UNSELECTED",false,false,false,false,action,true,false,false,false),
                new Case("INVALID_FOLDER",true,false,false,false,action,true,true,false,false),
                new Case("READING",true,false,false,false,ServerView105.PrimaryAction.START,false,true,false,false),
                new Case("STOPPED",true,false,false,false,ServerView105.PrimaryAction.START,true,true,false,false),
                new Case("RUNNING",true,false,false,true,ServerView105.PrimaryAction.JOIN,true,true,true,true),
                new Case("RUNNING",true,false,false,false,ServerView105.PrimaryAction.ACTIONS,true,false,true,true),
                new Case("RUNNING",true,true,false,false,ServerView105.PrimaryAction.ACTIONS,false,true,false,false),
                new Case("STARTING",true,true,true,false,ServerView105.PrimaryAction.START,false,false,false,false),
                new Case("RECOVERY_REQUIRED",true,false,false,false,ServerView105.PrimaryAction.RECOVER,true,true,false,false),
                new Case("WAITING_ALL_INSTALLED",true,false,false,false,ServerView105.PrimaryAction.START,false,true,true,false));
        for (Case test : cases) {
            var state = Map.of("phase",test.phase(),"updated","1000");
            var view = ServerView105.of(state,test.selected(),test.busy(),1000);
            var actual = ServerView105.controls(view,test.selected(),test.busy(),test.working(),test.join());
            check(actual.equals(new ServerView105.Controls(test.primary(),test.enabled(),test.more(),
                    test.stop(),test.restart())), "visible and enabled controls for "+test);
        }
    }

    private void publish(String phase,String generation,UUID id,String answer,String error) {
        state=Map.of("phase",phase,"run",run,"generation",generation,"request",id.toString(),
                "requestResult",answer,"error",error,"updated",Long.toString(System.currentTimeMillis()));
        time+=TimeUnit.SECONDS.toNanos(1);
        control.poll(server);
        worker.runNext();
    }

    private void submit(ServerControl.Action action) {
        check(control.submit(server,action,options(),result->{}),"submit "+action);
    }
    private static ServerControl.Options options() { return new ServerControl.Options(null,null,null); }

    private static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }

    private static final class ManualExecutor extends AbstractExecutorService {
        private final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
        private boolean stopped;
        void runNext(){tasks.removeFirst().run();}
        @Override public void execute(Runnable task){tasks.addLast(task);}
        @Override public void shutdown(){stopped=true;}
        @Override public List<Runnable> shutdownNow(){throw new UnsupportedOperationException();}
        @Override public boolean isShutdown(){return stopped;}
        @Override public boolean isTerminated(){return stopped&&tasks.isEmpty();}
        @Override public boolean awaitTermination(long timeout,TimeUnit unit){return isTerminated();}
    }
}
