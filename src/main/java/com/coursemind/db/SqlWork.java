package com.coursemind.db;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * 在给定连接上执行 SQL 的回调，允许抛出 SQLException。
 */
@FunctionalInterface
public interface SqlWork<T> {
    T run(Connection connection) throws SQLException;
}
