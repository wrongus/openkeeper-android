package okandroid.log;

import java.util.function.Supplier;

/** Same shape as java.lang.System.Logger, which Android does not have. */
public interface Logger {

    enum Level { ALL, TRACE, DEBUG, INFO, WARNING, ERROR, OFF }

    boolean isLoggable(Level level);

    void log(Level level, String msg);

    void log(Level level, String msg, Throwable thrown);

    void log(Level level, String format, Object... params);

    void log(Level level, Supplier<String> msg);

    void log(Level level, Supplier<String> msg, Throwable thrown);

    void log(Level level, Object obj);
}
