package com.praveen.copilot.repo; import com.praveen.copilot.model.DocumentEntity; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface Documents extends JpaRepository<DocumentEntity,Long>{ boolean existsByName(String n); List<DocumentEntity> findAllByOrderByIdDesc(); }
