package com.zufar.icedlatte.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

class DatabaseHealthConfigurationTest {
    @Test
    void validatesWithFiniteTimeoutAndReturnsTheConnection() throws Exception {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);
        assertThat(new DatabaseHealthConfiguration()
                        .dbHealthIndicator(source)
                        .health()
                        .getStatus())
                .isEqualTo(Status.UP);
        verify(connection).isValid(2);
        verify(connection).close();
        verify(connection, never()).getMetaData();
    }

    @Test
    void invalidConnectionIsDownAndClosed() throws Exception {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(false);
        assertThat(new DatabaseHealthConfiguration()
                        .dbHealthIndicator(source)
                        .health()
                        .getStatus())
                .isEqualTo(Status.DOWN);
        verify(connection).close();
    }

    @Test
    void acquisitionFailureIsDownWithoutExposingDriverDetails() throws Exception {
        var source = mock(DataSource.class);
        when(source.getConnection()).thenThrow(new SQLException("private connection details"));
        var health = new DatabaseHealthConfiguration().dbHealthIndicator(source).health();
        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("reason", "connection-unavailable");
        assertThat(health.getDetails().toString()).doesNotContain("private connection details");
    }
}
