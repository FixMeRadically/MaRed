package com.fixmer.genesis.technology.server.remote;

/** Result of a particular commit command. The signed round itself carries transfer authority. */
public enum RemoteCommit73 {
    COMMITTED, BUSY, WAITING_PLAYERS, ARTIFACT_CHANGED, EXPIRED,
    UNAVAILABLE, STALE_ROUND, IO_RETRY, REFUSED;

    public String code() { return "CONTROL73_COMMIT_"+name(); }
}
