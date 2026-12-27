package com.coursemind.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * SQLite 单连接封装。
 * <p>单用户场景下所有读写串行化，避免 SQLite 的写锁竞争；事务通过 {@link #inTx(SqlWork)} 显式控制。</p>
 */
public final class Db implements AutoCloseable {

    private final Connection connection;

    public Db(String jdbcUrl) {
        try {
            this.connection = DriverManager.getConnection(jdbcUrl);
            this.connection.setAutoCommit(true);
        } catch (SQLException e) {
            throw new IllegalStateException("无法打开数据库: " + jdbcUrl, e);
        }
    }

    /**
     * 执行只读或自动提交的写操作。
     */
    public synchronized <T> T query(SqlWork<T> work) {
        try {
            return work.run(connection);
        } catch (SQLException e) {
            throw new IllegalStateException("数据库操作失败", e);
        }
    }

    /**
     * 在单个事务中执行，异常时回滚。
     */
    public synchronized <T> T inTx(SqlWork<T> work) {
        boolean previous;
        try {
            previous = connection.getAutoCommit();
            connection.setAutoCommit(false);
        } catch (SQLException e) {
            throw new IllegalStateException("开启事务失败", e);
        }
        try {
            T result = work.run(connection);
            connection.commit();
            return result;
        } catch (SQLException e) {
            rollbackQuietly();
            throw new IllegalStateException("数据库事务失败", e);
        } catch (RuntimeException e) {
            rollbackQuietly();
            throw e;
        } finally {
            try {
                connection.setAutoCommit(previous);
            } catch (SQLException ignored) {
                // 连接即将关闭时忽略
            }
        }
    }

    private void rollbackQuietly() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // 保留原始异常
        }
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // 关闭失败不影响进程退出
        }
    }
}
