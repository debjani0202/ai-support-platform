package com.supportai.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.net.InetAddress;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class DatabaseAuthenticationVerificationTest {

    private static final String JDBC_URL = "jdbc:postgresql://127.0.0.1:5435/ai_support_db";
    private static final String APP_USER = "ai_support_app";

    @Test
    @DisplayName("Negative TCP test: incorrect password must be rejected with SQLSTATE 28P01")
    void testIncorrectPasswordIsRejected() {
        String invalidPassword = "deliberately_invalid_password_for_testing_rejection";

        SQLException exception = assertThrows(
                SQLException.class,
                () -> DriverManager.getConnection(JDBC_URL, APP_USER, invalidPassword),
                "Connection with incorrect password must be rejected by PostgreSQL"
        );

        // SQLSTATE 28P01: invalid_password
        assertEquals("28P01", exception.getSQLState(),
                "PostgreSQL must reject the invalid password with SQLSTATE 28P01 (invalid_password)");
    }

    @Test
    @DisplayName("Positive TCP test: valid DB_APP_PASSWORD succeeds, verifies non-loopback client addr and non-superuser role")
    void testValidPasswordSucceedsAndEnforcesLeastPrivilege() throws Exception {
        String appPassword = System.getenv("DB_APP_PASSWORD");
        assumeTrue(appPassword != null && !appPassword.isBlank(),
                "DB_APP_PASSWORD environment variable is not set; skipping positive authentication test");

        try (Connection conn = DriverManager.getConnection(JDBC_URL, APP_USER, appPassword);
             Statement stmt = conn.createStatement()) {

            try (ResultSet rs = stmt.executeQuery("SELECT current_user, session_user, inet_client_addr(), inet_server_addr()")) {
                assumeTrue(rs.next(), "Query for connection metadata must return a row");

                String currentUser = rs.getString("current_user");
                assertEquals(APP_USER, currentUser, "Connected current_user must be " + APP_USER);

                String sessionUser = rs.getString("session_user");
                assertEquals(APP_USER, sessionUser, "Connected session_user must be " + APP_USER);

                String clientAddr = rs.getString("inet_client_addr");
                assertNotNull(clientAddr, "inet_client_addr() must not be null for TCP connection");

                String serverAddr = rs.getString("inet_server_addr");
                System.out.println("TCP Authentication Verified: client_addr=" + clientAddr + ", server_addr=" + serverAddr + ", current_user=" + currentUser + ", session_user=" + sessionUser);

                InetAddress inetAddress = InetAddress.getByName(clientAddr);
                assertFalse(inetAddress.isLoopbackAddress(),
                        "Client address (" + clientAddr + ") must not be loopback to prove SCRAM HBA rule matched rather than local trust");
            }

            try (ResultSet rs = stmt.executeQuery("SELECT rolsuper, rolcreatedb, rolcreaterole FROM pg_roles WHERE rolname = current_user")) {
                assumeTrue(rs.next(), "Query for role attributes must return a row");

                assertFalse(rs.getBoolean("rolsuper"), "ai_support_app must not have superuser privileges");
                assertFalse(rs.getBoolean("rolcreatedb"), "ai_support_app must not have CREATEDB privilege");
                assertFalse(rs.getBoolean("rolcreaterole"), "ai_support_app must not have CREATEROLE privilege");
            }
        }
    }
}
