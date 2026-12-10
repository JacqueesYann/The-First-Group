package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HealthControllerTest {

    @Test
    void reportsReadyAndReturnsTheConnectionToThePool() throws SQLException {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);

        ResponseEntity<ApiResponse> response = new HealthController(source).health();

        assertEquals(200, response.getStatusCodeValue());
        assertEquals("UP", ((Map<?, ?>) response.getBody().getData()).get("status"));
        verify(connection).close();
    }

    @Test
    void reportsUnavailableWithoutExposingConnectionDetails() throws SQLException {
        DataSource source = mock(DataSource.class);
        when(source.getConnection()).thenThrow(new SQLException("private connection settings"));

        ResponseEntity<ApiResponse> response = new HealthController(source).health();

        assertEquals(503, response.getStatusCodeValue());
        assertEquals("SERVICE_UNAVAILABLE", response.getBody().getCode());
        assertEquals("DOWN", ((Map<?, ?>) response.getBody().getData()).get("status"));
        assertFalse(response.getBody().getMessage().contains("private"));
    }
}
