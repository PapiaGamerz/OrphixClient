package com.orphix.backend;

/** Entry point: configure with environment variables (see README.md), run behind HTTPS. */
public final class Server {
    public static void main(String[] args) throws Exception {
        Config cfg = Config.fromEnv(Dotenv.load(System.getenv()));
        Db db = new Db(cfg.dbPath());
        Api api = new Api(cfg, db, new Remote(cfg));
        int port = api.start();
        System.out.println("ORPHIX backend listening on port " + port + " (public URL " + cfg.publicUrl() + ")");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            api.stop();
            try { db.close(); } catch (Exception ignored) {}
        }));
    }
}
