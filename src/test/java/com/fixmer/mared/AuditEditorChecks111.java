package com.fixmer.mared;
import com.fixmer.genesis.technology.editor.CodeSyntaxLexer;
import com.fixmer.mared.gui2.framework.components.editor.*;
import com.fixmer.mared.gui2.framework.theme.MaredThemeRegistry;
import com.fixmer.mared.gui2.studio.action.*;
import com.fixmer.mared.services.threading.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Actual document/history/actions/scheduler. Does not exercise render or Minecraft input dispatch. */
public final class AuditEditorChecks111 {
    private static int checks;
    static void ok(boolean value){checks++;if(!value)throw new AssertionError("editor111 check "+checks);}
    static void await(Callable<Boolean> condition)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!condition.call()){if(System.nanoTime()>end)throw new AssertionError("editor111 timeout");Thread.sleep(2);}
    }
    private static void documentReplays() {
        var document = new EditorDocument();
        var history = new EditorHistory();
        document.setValue("left😀\nmiddle\nright");
        int initialRevision = document.contentVersion();
        int indexedOffset = document.codePointOffset(2, 3);
        var replacement = new Edit(1, 0, "middle", "β\r\nγ", 1, 0, 2, 1);
        document.applyEdit(replacement);
        history.record(replacement);
        ok(document.getValue().equals("left😀\nβ\nγ\nright"));
        ok(document.changedLineSince(initialRevision) == 1);
        ok(document.codePointOffset(3, 3) == indexedOffset - 3);
        ok(java.util.Arrays.equals(document.codePointPosition(indexedOffset - 3), new int[]{3, 3}));
        ok(history.undo(document));
        ok(document.getValue().equals("left😀\nmiddle\nright"));
        ok(history.redo(document));

        document.replaceRange(1, 0, 2, 1, "x\ny");
        int revision = document.contentVersion();
        long retained = history.retainedCharacters();
        ok(!history.undo(document));
        ok(history.undoSize() == 1 && history.redoSize() == 0);
        ok(history.retainedCharacters() == retained && document.contentVersion() == revision);
        ok(document.getValue().equals("left😀\nx\ny\nright"));
        document.replaceRange(2, 1, 1, 0, "ignored");
        document.replaceRange(1, -1, 2, 1, "ignored");
        ok(document.contentVersion() == revision);
        ok(java.util.Arrays.equals(document.codePointPosition(Integer.MAX_VALUE), new int[]{3, 5}));

        history.clear();
        document.setValue("\uD83D\n\uDE00");
        var join = new Edit(0, 1, "\n", "", 0, 1, 0, 1);
        document.applyEdit(join);
        history.record(join);
        ok(document.getValue().equals("😀") && document.cursorCol() == 0);
        ok(history.undo(document) && document.getValue().equals("\uD83D\n\uDE00"));
        ok(history.redo(document) && document.getValue().equals("😀"));

        document.setValue("head\n" + "a\n".repeat(20_000) + "end");
        document.codePointOffset(20_001, 3);
        int beforeBulk = document.contentVersion();
        document.replaceRange(1, 0, 15_001, 0, "β\rγ\r\n");
        ok(document.lineCount() == 5_004 && document.line(1).equals("β") && document.line(2).equals("γ"));
        ok(document.changedLineSince(beforeBulk) == 1 && document.contentVersion() == beforeBulk + 1);
        int last = document.lineCount() - 1;
        ok(java.util.Arrays.equals(document.codePointPosition(document.codePointOffset(last, 3)), new int[]{last, 3}));
    }

    private static void syntaxHighlighting() {
        var document = new EditorDocument();
        var previousTheme = MaredThemeRegistry.active();
        try {
            MaredThemeRegistry.setActive("dark");
            var script = SpanResolver.forFile("logic.MR", false, false, 0xffdddddd, SpanResolver.plain());
            var function = SpanResolver.forFile("main.MCFUNCTION", false, false, 0xffdddddd, script);
            ok(script == MaredScriptSpanResolver.INSTANCE && script != function);
            ok(SpanResolver.forFile("commands.txt", true, false, 0xffdddddd, function) == script);

            String interpolation = "$" + "{join (\"}\", $arg)}";
            String line = "say " + interpolation + "; log 1.5e-2 // comment";
            var spans = script.resolveSpans(0, line, document);
            ok(spans.stream().anyMatch(span -> span.start() == 4 && span.end() == 4 + interpolation.length()));
            int commentStart = line.indexOf("//");
            ok(spans.stream().anyMatch(span -> span.start() == commentStart && span.end() == line.length()));
            ok(spans == script.resolveSpans(0, line, document));
            MaredThemeRegistry.setActive("light");
            ok(spans.getFirst().color() != script.resolveSpans(0, line, document).getFirst().color());

            String macro = "$function #maps:start $(name)//rest";
            var functionSpans = function.resolveSpans(0, macro, document);
            int macroStart = macro.indexOf("$("), slash = macro.indexOf("//");
            ok(functionSpans.stream().anyMatch(span -> span.start() == macroStart && span.end() == slash));
            ok(functionSpans.stream().noneMatch(span -> span.start() == slash && span.end() == macro.length()));
            ok(function.resolveSpans(0, "  # text", document).getFirst().start() == 2);
            ok(function.resolveSpans(0, "a ".repeat(1500), document).isEmpty());

            var syntax = new CodeSyntaxSpanResolver(CodeSyntaxLexer.Language.JAVA, false, 0xffdddddd);
            document.setValue("/*" + "x".repeat(40_000) + "\ninside\n*/ class Z {}");
            ok(syntax.resolveSpans(0, document.line(0), document).isEmpty());
            var following = syntax.resolveSpans(1, document.line(1), document);
            ok(following.size() == 1 && following.getFirst().color() == syntax.color(CodeSyntaxLexer.Kind.COMMENT));
            document.replaceRange(0, 0, 0, 2, "//");
            following = syntax.resolveSpans(1, document.line(1), document);
            ok(following.size() == 1 && following.getFirst().color() != syntax.color(CodeSyntaxLexer.Kind.COMMENT));
            ok(SpanResolver.forFile("Test.java", false, true, 0xff101010, syntax) == syntax);
            ok(syntax.baseColor() == 0xff101010);

            for (var language : CodeSyntaxLexer.Language.values()) {
                var state = CodeSyntaxLexer.State.NORMAL;
                for (String source : new String[]{"key = value\\", "class Name {", " /* start", "end */ \"\"\"", "quoted", "\"\"\" end"}) {
                    var parsed = CodeSyntaxLexer.lex(language, source, state);
                    ok(parsed.next().equals(CodeSyntaxLexer.stateAfter(language, source, state)));
                    state = parsed.next();
                }
            }
        } finally {
            MaredThemeRegistry.setActive(previousTheme);
        }
    }

    public static void main(String[] args)throws Exception{
        documentReplays();
        syntaxHighlighting();
        for(String symbol:new String[]{"😀","𝄞","𐐷","a","я"}){
            EditorDocument d=new EditorDocument();String original="x"+symbol+"y";d.setValue(original);d.setCursor(0,1+symbol.length());
            d.deleteBeforeCursor();ok(d.getValue().equals("xy"));ok(d.cursorCol()==1);
            d.setValue(original);d.setCursor(0,1);d.deleteAfterCursor();ok(d.getValue().equals("xy"));
            d.setValue(original);d.setCursor(0,1);d.moveRight();ok(d.cursorCol()==1+symbol.length());d.moveLeft();ok(d.cursorCol()==1);
            d.startSelection(0,1);d.extendSelection(0,1+symbol.length());ok(d.getSelectedText().equals(symbol));
            EditorHistory h=new EditorHistory();Edit e=new Edit(0,1,symbol,"",0,1+symbol.length(),0,1);
            d.clearSelection();d.applyEdit(e);h.record(e);ok(d.getValue().equals("xy"));ok(h.undo(d));ok(d.getValue().equals(original));ok(h.redo(d));ok(d.getValue().equals("xy"));
        }
        EditorDocument d=new EditorDocument();d.setValue("x😀y");d.setCursor(0,2);ok(d.cursorCol()==1);d.startSelection(0,2);d.extendSelection(0,3);ok(d.getSelectedText().equals("😀"));
        d.setCursor(0,3);d.deleteNBeforeCursor(1);ok(d.getValue().equals("xy"));
        for(String clip:new String[]{"a\r\nb", "a\rb", "a\nb", "a\r\n", "😀\r\nb"}){
            d.setValue("xy");d.setCursor(0,1);int[] after=Edit.advancePosition(0,1,clip);
            Edit edit=new Edit(0,1,"",clip,0,1,after[0],after[1]);EditorHistory history=new EditorHistory();
            d.insertString(clip);history.record(edit);String inserted=d.getValue();ok(!inserted.contains("\r"));
            ok(history.undo(d));ok(d.getValue().equals("xy"));ok(history.redo(d));ok(d.getValue().equals(inserted));
        }
        d.setValue("a\rb\r\nc");ok(d.lineCount()==3);ok(d.getValue().equals("a\nb\nc"));
        Shortcut shortcut=Shortcut.parse("Ctrl+S");ok(shortcut!=null);ok(shortcut.matches(83,2|16|32));ok(!shortcut.matches(83,2|1));ok(Shortcut.parse("Ctrl+S+")==null);
        AtomicInteger command=new AtomicInteger(),script=new AtomicInteger();
        EditorActionRegistry registry=new EditorActionRegistry();
        registry.register(EditorAction.of("command","command","Ctrl+S",ctx->command.incrementAndGet()).inScope(EditorAction.Scope.COMMANDS));
        registry.register(EditorAction.of("script","script","Ctrl+S",ctx->script.incrementAndGet()).inScope(EditorAction.Scope.SCRIPTS));
        ok(registry.findConflicts().isEmpty());EditorActionContext ctx=new EditorActionContext(null,null,null,null);
        ok(registry.executeByKey(83,2|16,ctx));ok(command.get()==1&&script.get()==0);ctx.setCommandsActive(false);
        ok(registry.executeByKey(83,2|32,ctx));ok(command.get()==1&&script.get()==1);ok(!registry.execute("command",ctx));ok(registry.execute("script",ctx));
        ok(new EditorActionRegistry().findConflicts().isEmpty());
        ConcurrentLinkedQueue<Runnable> callbacks=new ConcurrentLinkedQueue<>();
        MainThreadDispatcher main=new MainThreadDispatcher(){
            public void execute(Runnable work){callbacks.add(work);}
            public <T> CompletableFuture<T> submit(Callable<T> work){throw new UnsupportedOperationException();}
            public boolean isMainThread(){return true;}
        };
        AsyncTaskScheduler scheduler=new AsyncTaskScheduler(1,main);
        try{
            AtomicInteger success=new AtomicInteger(),errors=new AtomicInteger();
            TaskHandle finished=scheduler.submit(()->42,v->success.set(v),e->errors.incrementAndGet());finished.future().get(5,TimeUnit.SECONDS);await(()->!callbacks.isEmpty());
            ok(success.get()==0);callbacks.remove().run();ok(success.get()==42);ok(!finished.cancel());ok(!finished.isCancelled());
            TaskHandle failed=scheduler.submit(()->{throw new IllegalStateException("expected");},v->success.incrementAndGet(),e->errors.incrementAndGet());
            try{failed.future().get(5,TimeUnit.SECONDS);throw new AssertionError("failure swallowed");}catch(ExecutionException expected){checks++;}
            await(()->!callbacks.isEmpty());callbacks.remove().run();ok(errors.get()==1&&success.get()==42);
            CountDownLatch started=new CountDownLatch(1);AtomicBoolean interrupted=new AtomicBoolean();
            TaskHandle running=scheduler.submit(()->{started.countDown();try{new CountDownLatch(1).await();}catch(InterruptedException e){interrupted.set(true);}});
            ok(started.await(5,TimeUnit.SECONDS));TaskHandle pending=scheduler.submit(()->{throw new AssertionError("cancelled queue ran");});ok(pending.cancel());ok(running.cancel());await(interrupted::get);await(()->scheduler.activeTaskCount()==0);ok(pending.isCancelled());
            scheduler.submit(()->9,v->success.set(v),e->errors.incrementAndGet()).future().get(5,TimeUnit.SECONDS);await(()->!callbacks.isEmpty());scheduler.shutdown();callbacks.remove().run();ok(success.get()==42);ok(scheduler.isShutdown());
        }finally{scheduler.shutdown();}
        AsyncTaskScheduler stopping=new AsyncTaskScheduler(1,main);
        try{
            CountDownLatch started=new CountDownLatch(1);
            TaskHandle active=stopping.submit(()->{started.countDown();try{new CountDownLatch(1).await();}catch(InterruptedException expected){Thread.currentThread().interrupt();}});
            ok(started.await(5,TimeUnit.SECONDS));TaskHandle waiting=stopping.submit(()->{throw new AssertionError("abandoned task ran");});
            stopping.shutdown();await(()->stopping.activeTaskCount()==0);ok(active.isCancelled());ok(waiting.isCancelled());ok(waiting.isDone());ok(stopping.queueSize()==0);
        }finally{stopping.shutdown();}
        CancellationToken token=new CancellationToken();token.cancel();AsyncTaskScheduler precancelled=new AsyncTaskScheduler(1,main);
        try{TaskHandle handle=precancelled.submit("cancelled",()->{throw new AssertionError("pre-cancelled task ran");},null,null,token);ok(handle.isCancelled());ok(precancelled.activeTaskCount()==0);}finally{precancelled.shutdown();}
        System.out.println("Audit111 Unicode/history/scopes/shortcut/scheduler checks passed: "+checks);
    }
}
