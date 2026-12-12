package com.fixmer.genesis.technology.server.remote;

import java.awt.GraphicsEnvironment;
import java.nio.file.*;
import java.io.*;
import javax.swing.SwingUtilities;

/** Portable host entry. Controls/report do not deploy a mod or invoke a Python launcher. */
public final class ServerLauncher104 {
    private ServerLauncher104() {}
    public static void main(String[] args) throws Exception {
        Path initial=Path.of("").toAbsolutePath();
        try{Path own=Path.of(ServerLauncher104.class.getProtectionDomain().getCodeSource().getLocation().toURI());if(Files.isRegularFile(own)&&Files.isDirectory(own.getParent().resolve("libraries")))initial=own.getParent();}catch(Exception ignored){}
        if(args.length==0&&!GraphicsEnvironment.isHeadless()){Path folder=initial;SwingUtilities.invokeLater(()->ServerHost105.show(folder,ServerApp104.javaExecutable(),ServerLauncher104::deploy));return;}
        if (args.length > 2) throw usage();
        String action=args.length==0?"start":args[0];Path server=args.length>1?Path.of(args[1]).toAbsolutePath():initial;
        if (action.equals("status")) {
            System.out.println(ServerControl.read(server, false).state());
            return;
        }
        ServerControl.Action command;
        try {
            command = ServerControl.Action.parse(action);
        } catch (IllegalArgumentException bad) {
            throw usage();
        }
        var result = ServerControl.execute(server, command,
                new ServerControl.Options(ServerApp104.javaExecutable(), null, (folder, operation) -> deploy(folder)));
        switch (command) {
            case START, REPAIR -> System.out.println(ServerControl.read(server, false).state());
            case REPORT -> System.out.println(result.report());
            case ACKNOWLEDGE -> System.out.println("ACKNOWLEDGED");
            default -> System.out.println(result.code());
        }
    }
    private static IllegalArgumentException usage() {
        return new IllegalArgumentException("start/status/restart/stop/repair/report/acknowledge <server folder>");
    }
    private static Path deploy(Path server)throws IOException{return ServerApp104.deploy(server,ServerLauncher104.class.getResourceAsStream("/genesis/server59/controller.zip"),ServerLauncher104.class.getResourceAsStream("/genesis/server104/mared.jar"));}
}
