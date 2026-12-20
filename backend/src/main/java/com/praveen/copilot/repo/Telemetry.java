package com.praveen.copilot.repo; import com.praveen.copilot.model.TelemetryEntity; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface Telemetry extends JpaRepository<TelemetryEntity,Long>{ List<TelemetryEntity> findTop50ByOrderByIdDesc(); }
