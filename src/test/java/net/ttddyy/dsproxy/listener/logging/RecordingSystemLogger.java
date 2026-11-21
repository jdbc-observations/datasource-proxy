package net.ttddyy.dsproxy.listener.logging;

import java.text.MessageFormat;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * {@link System.Logger} that records {@code "LEVEL message"} entries at or above a minimum level.
 */
public class RecordingSystemLogger implements System.Logger {

    public final List<String> messages = new CopyOnWriteArrayList<>();

    private final String name;
    private final Level minLevel;

    public RecordingSystemLogger(String name, Level minLevel) {
        this.name = name;
        this.minLevel = minLevel;
    }

    @Override
    public String getName() {
        return this.name;
    }

    @Override
    public boolean isLoggable(Level level) {
        return level.getSeverity() >= this.minLevel.getSeverity();
    }

    @Override
    public void log(Level level, ResourceBundle bundle, String msg, Throwable thrown) {
        this.messages.add(level + " " + msg);
    }

    @Override
    public void log(Level level, ResourceBundle bundle, String format, Object... params) {
        this.messages.add(level + " " + (params == null || params.length == 0 ? format : MessageFormat.format(format, params)));
    }
}
