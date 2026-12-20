package com.praveen.copilot.repo; import com.praveen.copilot.model.ChunkEntity; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface Chunks extends JpaRepository<ChunkEntity,Long>{ List<ChunkEntity> findByDocumentId(Long id); void deleteByDocumentId(Long id); }
