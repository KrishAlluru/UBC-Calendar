package ca.ubc.gdaay;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * Opens the app's SQLite database file and makes sure its tables exist.
 */
final class Database {

    private Database() { }

    /**
     * Opens the SQLite database stored in the file at {@code path}, creating the file and
     * any missing tables if needed.
     *
     * @param path the database file, e.g. "app.db" locally or "/data/app.db" on the server
     * @return a DataSource that opens a new, fully configured connection to that file on
     *         every call to getConnection(); safe to use from many threads
     * @throws SQLException if the file cannot be opened or the tables cannot be created
     */
    static DataSource open(String path) throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        // These settings are applied to every connection the DataSource opens.
        config.enforceForeignKeys(true);                   // SQLite ignores REFERENCES otherwise
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);       // reads don't wait for writes
        config.setBusyTimeout(5_000);                // wait up to 5 s for another writer
        config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);  // writers take turns

        SQLiteDataSource dataSource = new SQLiteDataSource(config);
        dataSource.setUrl("jdbc:sqlite:" + path);
        createTables(dataSource);
        return dataSource;
    }

    private static void createTables(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS events (
                    id       INTEGER PRIMARY KEY AUTOINCREMENT,
                    type     TEXT    NOT NULL CHECK (type IN
                                 ('deadline', 'exam', 'online_session', 'in_person_session')),
                    course   TEXT    NOT NULL,
                    name     TEXT    NOT NULL,
                    creator  INTEGER NOT NULL,
                    start_at INTEGER NOT NULL,              -- epoch seconds, UTC; also works as due time for deadlines
                    end_at   INTEGER,                       -- NULL if the event has no end time
                    location TEXT,                          -- for exams and in-person study sessions
                    link     TEXT,                          -- for deadlines and online study sessions
                    deleted  INTEGER NOT NULL DEFAULT 0     -- 1 once it gets deleted
                    confirmed INTEGER NOT NULL DEFAULT 0    -- 1 once it gets confirmed
                )""");
            statement.execute("""
                CREATE TABLE IF NOT EXISTS votes (
                    event_id INTEGER NOT NULL REFERENCES events(id),
                    user_id  INTEGER NOT NULL,
                    value    INTEGER NOT NULL CHECK (value IN (-1, 1)),
                    PRIMARY KEY (event_id, user_id)  -- at most one vote per user per event
                )""");
        }
    }
}