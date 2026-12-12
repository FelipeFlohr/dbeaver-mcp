package dev.felipeflohr.dbeavermcp.testsupport;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverPropertyInfo;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.stream.IntStream;

public final class FakeJdbc implements Driver {

    public static final String URL = "jdbc:fake:db";

    private final Map<String, Answer> answers = new ConcurrentHashMap<>();
    private final List<FakeConnection> connections = new CopyOnWriteArrayList<>();
    private final AtomicInteger runningStatements = new AtomicInteger();
    private final AtomicInteger mostConcurrentStatements = new AtomicInteger();
    private volatile Duration statementDuration = Duration.ZERO;
    private volatile Duration connectDuration = Duration.ZERO;
    private final AtomicInteger connectAttempts = new AtomicInteger();
    private volatile boolean newConnectionsBroken;
    private volatile RuntimeException connectFailure;
    private volatile boolean refusingConnections;
    private final List<String> connectedUrls = new CopyOnWriteArrayList<>();

    public FakeJdbc answer(String sql, List<String> columns, List<List<Object>> rows) {
        answers.put(sql, new Answer(columns, rows));
        return this;
    }

    public FakeJdbc answerNumbers(String sql, int count) {
        List<List<Object>> rows = IntStream.rangeClosed(1, count).<List<Object>>mapToObj(List::of).toList();
        return answer(sql, List.of("n"), rows);
    }

    public FakeJdbc slowStatements(Duration duration) {
        statementDuration = duration;
        return this;
    }

    public FakeJdbc slowConnect(Duration duration) {
        connectDuration = duration;
        return this;
    }

    public void breakOpenConnections() {
        connections.forEach(connection -> connection.broken = true);
    }

    public void breakEveryConnection() {
        newConnectionsBroken = true;
        breakOpenConnections();
    }

    public void refuseConnections() {
        refusingConnections = true;
        breakOpenConnections();
    }

    public void failOnConnect(RuntimeException failure) {
        connectFailure = failure;
    }

    public int connectAttempts() {
        return connectAttempts.get();
    }

    public List<String> connectedUrls() {
        return List.copyOf(connectedUrls);
    }

    public int connectionsOpened() {
        return connections.size();
    }

    public long connectionsStillOpen() {
        return connections.stream().filter(connection -> !connection.closed).count();
    }

    public int mostConcurrentStatements() {
        return mostConcurrentStatements.get();
    }

    @Override
    public Connection connect(String url, Properties info) throws SQLException {
        if (!acceptsURL(url)) {
            return null;
        }
        connectAttempts.incrementAndGet();
        connectedUrls.add(url);
        if (connectFailure != null) {
            throw connectFailure;
        }
        if (refusingConnections) {
            throw new SQLException("connection refused", "08001");
        }
        pause(connectDuration);
        FakeConnection connection = new FakeConnection();
        connection.broken = newConnectionsBroken;
        connections.add(connection);
        return proxy(Connection.class, connection);
    }

    @Override
    public boolean acceptsURL(String url) {
        return url.startsWith(URL);
    }

    @Override
    public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
        return new DriverPropertyInfo[0];
    }

    @Override
    public int getMajorVersion() {
        return 1;
    }

    @Override
    public int getMinorVersion() {
        return 0;
    }

    @Override
    public boolean jdbcCompliant() {
        return false;
    }

    @Override
    public Logger getParentLogger() {
        return Logger.getLogger(FakeJdbc.class.getName());
    }

    private ResultSet execute(String sql) throws SQLException {
        int running = runningStatements.incrementAndGet();
        mostConcurrentStatements.accumulateAndGet(running, Math::max);
        try {
            Thread.sleep(statementDuration.toMillis());
            Answer answer = answers.get(sql);
            if (answer == null) {
                throw new SQLException("relation does not exist: " + sql, "42P01");
            }
            return proxy(ResultSet.class, new FakeResultSet(answer));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("interrupted", e);
        } finally {
            runningStatements.decrementAndGet();
        }
    }

    private static void pause(Duration duration) throws SQLException {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("interrupted", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(), new Class<?>[] {type}, handler);
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class || type == long.class || type == short.class || type == byte.class) {
            return 0;
        }
        return null;
    }

    private record Answer(
            List<String> columns,
            List<List<Object>> rows
    ) {}

    private abstract static class Handler implements InvocationHandler {

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
            return handle(method.getName(), arguments == null ? new Object[0] : arguments, method);
        }

        abstract Object handle(String name, Object[] arguments, Method method) throws Throwable;
    }

    private final class FakeConnection extends Handler {

        private volatile boolean broken;
        private volatile boolean closed;

        @Override
        Object handle(String name, Object[] arguments, Method method) throws SQLException {
            return switch (name) {
                case "createStatement" -> proxy(Statement.class, new FakeStatement(this));
                case "isClosed" -> closed || broken;
                case "isValid" -> !closed && !broken;
                case "close" -> {
                    closed = true;
                    yield null;
                }
                case "rollback" -> {
                    failIfBroken();
                    yield null;
                }
                case "getAutoCommit" -> false;
                case "isReadOnly" -> true;
                default -> defaultValue(method.getReturnType());
            };
        }

        private void failIfBroken() throws SQLException {
            if (broken) {
                throw new SQLException("connection reset", "08006");
            }
        }
    }

    private final class FakeStatement extends Handler {

        private final FakeConnection connection;

        private FakeStatement(FakeConnection connection) {
            this.connection = connection;
        }

        @Override
        Object handle(String name, Object[] arguments, Method method) throws SQLException {
            if ("executeQuery".equals(name)) {
                connection.failIfBroken();
                return execute((String) arguments[0]);
            }
            return defaultValue(method.getReturnType());
        }
    }

    private static final class FakeResultSet extends Handler {

        private final Answer answer;
        private int row = -1;

        private FakeResultSet(Answer answer) {
            this.answer = answer;
        }

        @Override
        Object handle(String name, Object[] arguments, Method method) {
            return switch (name) {
                case "next" -> ++row < answer.rows().size();
                case "getObject" -> answer.rows().get(row).get((Integer) arguments[0] - 1);
                case "getMetaData" -> proxy(ResultSetMetaData.class, new FakeMetaData(answer.columns()));
                default -> defaultValue(method.getReturnType());
            };
        }
    }

    private static final class FakeMetaData extends Handler {

        private final List<String> columns;

        private FakeMetaData(List<String> columns) {
            this.columns = columns;
        }

        @Override
        Object handle(String name, Object[] arguments, Method method) {
            return switch (name) {
                case "getColumnCount" -> columns.size();
                case "getColumnLabel", "getColumnName" -> columns.get((Integer) arguments[0] - 1);
                case "getColumnTypeName" -> "varchar";
                case "getColumnType" -> Types.VARCHAR;
                default -> defaultValue(method.getReturnType());
            };
        }
    }
}
