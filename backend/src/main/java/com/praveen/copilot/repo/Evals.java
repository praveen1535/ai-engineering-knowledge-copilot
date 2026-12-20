package com.praveen.copilot.repo; import com.praveen.copilot.model.EvalEntity; import org.springframework.data.jpa.repository.JpaRepository; import java.util.List;
public interface Evals extends JpaRepository<EvalEntity,Long>{ List<EvalEntity> findTop100ByOrderByIdDesc(); }
