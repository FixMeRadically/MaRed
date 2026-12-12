package com.fixmer.mared;

import com.fixmer.genesis.technology.permissions.DeviceKey153;
import com.fixmer.genesis.technology.permissions.DeviceSessions153;
import com.fixmer.genesis.technology.permissions.DeviceTrust153;
import com.fixmer.genesis.technology.permissions.MaopPolicy113;
import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;
import com.fixmer.genesis.technology.server.remote.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

public final class DeviceRolloutChecks {
    private static final String INVENTORY = "a".repeat(64);
    private static int checks;

    private record Player(UUID account, Object connection, DeviceKey153 device, KeyPair transfer, String ticket) {}

    private static Player enroll(Path root, String name, DeviceTrust153 trust, DeviceSessions153 sessions) throws Exception {
        var account = UUID.randomUUID();
        var connection = new Object();
        var device = DeviceKey153.load(root.resolve(name));
        var transfer = DeviceRollout.transferKey();
        var publicKey = DeviceRollout.encodeKey(transfer.getPublic());
        var hello = sessions.begin(account, connection, device.publicEncoded(), publicKey);
        var ticket = hello.get("ticket153");
        String challenge = hello.get("challenge153");
        DeviceSessions153.requireChallenge(challenge, account, ticket, publicKey);
        refused(() -> DeviceSessions153.requireChallenge(challenge, account, ticket,
                DeviceRollout.encodeKey(DeviceRollout.transferKey().getPublic())));
        refused(() -> DeviceSessions153.requireChallenge(challenge, account, UUID.randomUUID().toString(), publicKey));
        refused(() -> DeviceSessions153.requireChallenge(challenge, UUID.randomUUID(), ticket, publicKey));
        refused(() -> sessions.prove(account, new Object(), ticket, device.sign(challenge)));
        sessions.prove(account, connection, ticket, device.sign(challenge));
        check(sessions.transfer(account, connection) == null);
        trust.change(account, device.fingerprint(), true);
        check(transfer.getPublic().equals(sessions.transfer(account, connection)));
        refused(() -> sessions.prove(account, connection, ticket, device.sign(challenge)));
        return new Player(account, connection, device, transfer, ticket);
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("mared-rollout-check-");
        try {
            var trust = new DeviceTrust153(root.resolve("trust"));
            var sessions = new DeviceSessions153(trust, System::nanoTime);
            var first = enroll(root, "first", trust, sessions);
            var second = enroll(root, "second", trust, sessions);
            var identity = root.resolve("publisher");
            Publication83.initialize(identity);
            String signer = FirstLaunchFiles.sha(Files.readAllBytes(identity.resolve("public.der")));
            long now = System.currentTimeMillis();
            var offer = new RemoteOffer69("game.example.org:35565", "https://mods.example.org:8443/genesis/",
                    UUID.randomUUID(), UUID.randomUUID(), null, "1.21.1", "21.1.265",
                    1, now, now + 3600000, 128, "b".repeat(64), signer);
            var room = ControlRoom73.create(root.resolve("control"), identity, offer, UUID.randomUUID(), UUID.randomUUID(),
                    Map.of(first.account(), first.device().fingerprint(), second.account(), second.device().fingerprint()));
            check(!DeviceRollout.local(offer.game(), offer.endpoint()));
            check(DeviceRollout.local("[::1]:25565", "https://127.0.0.1:8443/"));
            check(RemoteJoinRoute.canUse("192.168.2.9:25565", offer.game(), DeviceRollout.MODE));
            check(!RemoteJoinRoute.canUse("192.168.2.9:25565", offer.game(), "LOCAL_OFFLINE"));
            check(!DeviceRollout.local("localhost:25565", offer.endpoint()));

            for (Player player : new Player[]{first, second}) {
                Player other = player == first ? second : first;
                var member = room.member(player.account());
                UUID ticket = UUID.randomUUID();
                var envelope = ControlWire73.decode(room.deviceConfig(member, ticket, player.transfer().getPublic()));
                check(envelope.keySet().equals(java.util.Set.of("publisher", "signed")));
                String signed = new String(Base64.getDecoder().decode(envelope.get("signed")), java.nio.charset.StandardCharsets.US_ASCII);
                check(!signed.contains("secret=") && !signed.contains(HexFormat.of().formatHex(member.secret)));
                refused(() -> DeviceRollout.open(envelope, other.transfer(), player.device().fingerprint()));
                refused(() -> DeviceRollout.open(envelope, player.transfer(), other.device().fingerprint()));
                var changed = new HashMap<>(envelope);
                byte[] damaged = Base64.getDecoder().decode(changed.get("signed"));
                damaged[damaged.length / 2] ^= 1;
                changed.put("signed", Base64.getEncoder().encodeToString(damaged));
                refused(() -> DeviceRollout.open(changed, player.transfer(), player.device().fingerprint()));

                var control = new HashMap<>(DeviceRollout.open(envelope, player.transfer(), player.device().fingerprint()));
                check("WAITING".equals(control.remove("stage")));
                ControlHttp73.validateConfig(control);
                check(control.get("ticket").equals(ticket.toString()) && control.get("account").equals(player.account().toString()));
                check(control.get("secret").equals(HexFormat.of().formatHex(member.secret)));
                var old = new HashMap<>(control);
                old.put("authMode", "LOCAL_OFFLINE");
                old.remove("device");
                refused(() -> ControlHttp73.validateConfig(old));
                refused(() -> room.member(player.account(), false, other.device().fingerprint()));

                var choice = new RemoteConsent72.Choice(room.round, offer.release(), offer.archiveSha(), ticket, UUID.randomUUID(), true);
                byte[] body = DeviceRollout.choice(choice, player.account());
                String proof = player.device().sign(Base64.getEncoder().encodeToString(body));
                check(sessions.verify(player.account(), player.connection(), body, proof));
                check(!sessions.verify(player.account(), other.connection(), body, proof));
                var declined = new RemoteConsent72.Choice(choice.round(), choice.release(), choice.sha(), choice.ticket(), choice.request(), false);
                check(!sessions.verify(player.account(), player.connection(), DeviceRollout.choice(declined, player.account()), proof));
                refused(() -> room.receipt(receipt(room, member, "PREPARED")));
                room.decision(player.account(), "ACCEPTED");
                room.receipt(receipt(room, member, "PREPARED"));
            }
            var restored = ControlRoom73.restore(room.root, identity);
            check(restored.member(first.account()).device.equals(first.device().fingerprint()));
            check(restored.member(first.account()).state.equals("PREPARED") && restored.member(second.account()).state.equals("PREPARED"));
            restored.commit();
            restored.receipt(receipt(restored, restored.member(first.account()), "INSTALLED"));
            refused(() -> restored.receipt(receipt(restored, restored.member(first.account()), "JOINED")));
            restored.admit();
            var issuer = new DeviceRollout.SessionSigner(identity);
            var confirm = issuer.confirm(sessions.rolloutSession(first.account(), first.connection()));
            check(signer.equals(DeviceRollout.verifySession(confirm.get("rolloutProof"), confirm.get("rolloutPublisher"),
                    first.account(), first.ticket(), first.device().fingerprint(), first.transfer().getPublic())));
            refused(() -> DeviceRollout.verifySession(confirm.get("rolloutProof"), confirm.get("rolloutPublisher"),
                    first.account(), first.ticket(), first.device().fingerprint(), second.transfer().getPublic()));
            restored.receipt(receipt(restored, restored.member(first.account()), "JOINED"));
            check(restored.member(first.account()).state.equals("JOINED"));
            trust.change(first.account(), first.device().fingerprint(), false);
            check(sessions.rolloutSession(first.account(), first.connection()).isEmpty());
            check(sessions.transfer(first.account(), first.connection()) == null);
            restored.closeRound();
            var legacy = ControlRoom73.create(room.root, identity, offer, UUID.randomUUID(), UUID.randomUUID(), java.util.List.of(first.account()));
            check(ControlRoom73.restore(legacy.root, identity).member(first.account()).device.isEmpty());
            approval(root.resolve("controller"), first.device().fingerprint());
            System.out.println("Device rollout checks: " + checks);
        } finally {
            try (var files = Files.walk(root)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void approval(Path profile, String fingerprint) throws Exception {
        Path owner=Files.createDirectories(profile.resolve(".genesis/server104"));
        UUID run=UUID.randomUUID(), request=UUID.randomUUID();
        byte[] key=new byte[32];
        long now=System.currentTimeMillis();
        var ticket=new HashMap<>(Map.of("schema","1","run",run.toString(),"generation","3","request",request.toString(),
                "target","PlayerOne","device",fingerprint,"allow","true","at",Long.toString(now)));
        check(DeviceApproval.parse("/maop trust PlayerOne "+fingerprint).target().equals("PlayerOne"));
        check(!DeviceApproval.parse("maop untrust PlayerOne "+fingerprint).allow());
        refused(()->DeviceApproval.parse("maop trust PlayerOne "+fingerprint+"\nop PlayerOne"));
        var channel=new DeviceApproval(owner,run,"3",key);
        var received=new java.util.ArrayList<DeviceApproval.Decision>();
        Path message=owner.resolve("device-approval.request");
        ticket.put("generation","2");
        Files.write(message,LocalApply67.sign(key,ticket));
        channel.poll(received::add,now);
        check(received.isEmpty());
        ticket.put("generation","3");
        Files.write(message,LocalApply67.sign(key,ticket));
        channel.poll(received::add,now);
        check(received.size()==1&&received.getFirst().device().equals(fingerprint));
        channel.poll(received::add,now);
        check(received.size()==1);

        channel.enableRoles();
        check(LocalApply67.verify(key,Files.readAllBytes(owner.resolve("device-approval.capability")))
                .equals(Map.of("schema","2","run",run.toString(),"generation","3")));
        var policy=new MaopPolicy113(profile.resolve("policy"));
        var target=UUID.randomUUID();
        var grant=new HashMap<>(Map.of("schema","2","run",run.toString(),"generation","2",
                "request",UUID.randomUUID().toString(),"target",target.toString(),"role","WORKSPACE","at",Long.toString(now)));
        DeviceApproval.ApplyChange apply=change->{
            var assignment=(DeviceApproval.RoleChange)change;
            policy.change(UUID.fromString(assignment.target()),assignment.role(),policy.state().revision());
        };
        Files.write(message,LocalApply67.sign(key,grant));
        channel.pollChanges(apply,now);
        check(!policy.state().allows(target,"WORKSPACE_CREATE"));
        grant.put("generation","3");
        Files.write(message,LocalApply67.sign(key,grant));
        channel.poll(received::add,now);
        check(!policy.state().allows(target,"WORKSPACE_CREATE"));
        channel.pollChanges(apply,now);
        check(policy.state().allows(target,"WORKSPACE_CREATE")&&!policy.state().allows(target,"SHUTDOWN"));
        long revision=policy.state().revision();
        channel.pollChanges(apply,now);
        check(policy.state().revision()==revision);
        grant.put("request",UUID.randomUUID().toString());
        grant.put("role","NONE");
        Files.write(message,LocalApply67.sign(key,grant));
        channel.pollChanges(apply,now);
        check(!policy.state().allows(target,"WORKSPACE_CREATE"));
        ticket.put("request",UUID.randomUUID().toString());
        ticket.put("at",Long.toString(now-90_000));
        Files.write(message,LocalApply67.sign(key,ticket));
        channel.poll(received::add,now);
        check(received.size()==1);
    }

    private static byte[] receipt(ControlRoom73 room, ControlRoom73.Member member, String action) throws Exception {
        return LocalApply67.sign(member.secret, Map.of("schema", "73", "round", room.round.toString(),
                "client", member.id.toString(), "request", UUID.randomUUID().toString(), "action", action,
                "archive", room.offer.archiveSha(), "inventory", INVENTORY));
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Check " + checks);
        checks++;
    }

    @FunctionalInterface private interface Checked { void run() throws Exception; }

    private static void refused(Checked work) throws Exception {
        try {
            work.run();
        } catch (IOException | SecurityException | IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Invalid operation accepted at check " + checks);
    }
}
