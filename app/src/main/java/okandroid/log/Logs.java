package okandroid.log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

/**
 * Sends the game's log to a file the player can share, and to stdout (logcat on Android).
 */
public final class Logs {

    private static final long MAX_BYTES = 4L * 1024 * 1024;
    private static Writer out;
    private static long written;
    private static final int[] COUNTS = new int[Logger.Level.values().length];

    private Logs() {
    }

    public static Logger getLogger(String name) {
        return new FileLogger(name);
    }

    /** Starts a new log file, keeping the previous one next to it. */
    public static synchronized void open(File file) throws IOException {
        if (out != null) {
            out.close();
        }
        if (file.exists()) {
            File old = new File(file.getParentFile(), "previous-" + file.getName());
            old.delete();
            file.renameTo(old);
        }
        out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8);
        written = 0;
    }

    public static synchronized void write(Logger.Level level, String name, String msg, Throwable thrown) {
        COUNTS[level.ordinal()]++;
        String line = level + " " + name.substring(name.lastIndexOf('.') + 1) + ": " + msg;
        if (thrown != null) {
            StringWriter trace = new StringWriter();
            thrown.printStackTrace(new PrintWriter(trace));
            line += "\n" + trace;
        }
        System.out.println(line);
        if (out == null || written > MAX_BYTES) {
            return;
        }
        try {
            out.write(line);
            out.write('\n');
            out.flush();
            written += line.length() + 1;
        } catch (IOException e) {
            out = null;
        }
    }

    /** How many lines of this level there were since the start */
    public static synchronized int count(Logger.Level level) {
        return COUNTS[level.ordinal()];
    }

    /** Also collect what jMonkeyEngine and Nifty log through java.util.logging. */
    public static Handler julHandler() {
        return new Handler() {
            @Override
            public void publish(LogRecord r) {
                if (!isLoggable(r)) {
                    return;
                }
                String msg = r.getMessage();
                if (msg != null && r.getParameters() != null && r.getParameters().length > 0) {
                    msg = format(msg, r.getParameters());
                }
                int v = r.getLevel().intValue();
                write(v >= 1000 ? Logger.Level.ERROR : v >= 900 ? Logger.Level.WARNING : Logger.Level.INFO,
                        r.getLoggerName() == null ? "jul" : r.getLoggerName(), msg, r.getThrown());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
    }

    static String format(String format, Object... params) {
        if (format == null || params == null || params.length == 0) {
            return format;
        }
        try {
            return MessageFormat.format(format, params);
        } catch (IllegalArgumentException e) {
            return format;
        }
    }

    private static final class FileLogger implements Logger {

        private final String name;

        FileLogger(String name) {
            this.name = name;
        }

        @Override
        public boolean isLoggable(Level level) {
            return level != Level.OFF && level.compareTo(Level.INFO) >= 0;
        }

        private void emit(Level level, String msg, Throwable t) {
            if (isLoggable(level)) {
                write(level, name, msg, t);
            }
        }

        @Override
        public void log(Level level, String msg) {
            emit(level, msg, null);
        }

        @Override
        public void log(Level level, String msg, Throwable thrown) {
            emit(level, msg, thrown);
        }

        @Override
        public void log(Level level, String format, Object... params) {
            if (isLoggable(level)) {
                emit(level, format(format, params), null);
            }
        }

        @Override
        public void log(Level level, Supplier<String> msg) {
            if (isLoggable(level)) {
                emit(level, msg.get(), null);
            }
        }

        @Override
        public void log(Level level, Supplier<String> msg, Throwable thrown) {
            if (isLoggable(level)) {
                emit(level, msg.get(), thrown);
            }
        }

        @Override
        public void log(Level level, Object obj) {
            emit(level, String.valueOf(obj), null);
        }
    }
}
