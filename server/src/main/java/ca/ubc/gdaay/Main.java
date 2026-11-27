package ca.ubc.gdaay;

import java.sql.SQLException;

import io.javalin.Javalin;
import io.javalin.http.staticfiles.Location;

public class Main {

    public static void main(String[] args) throws SQLException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "7070"));
        String dbPath = System.getenv().getOrDefault("DB_PATH", "app.db");
        SharedCalendarModel model = new SharedCalendarModel(Database.open(dbPath));
        create(model).start(port);
    }

    public static Javalin create(SharedCalendarModel model) {
        ApiController api = new ApiController(model);
        return Javalin.create(config -> {
            api.register(config.routes);
            // The Docker build copies the Vue app (web/dist) into resources/public.
            // In local dev it isn't there, so run `npm run dev` in web/ instead.
            if (Main.class.getResource("/public") != null) {
                config.staticFiles.add("/public", Location.CLASSPATH);
            }
        });
    }
}
