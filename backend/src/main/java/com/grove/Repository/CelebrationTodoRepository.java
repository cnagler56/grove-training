package com.grove.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.CelebrationTodo;

@Repository
public interface CelebrationTodoRepository extends JpaRepository<CelebrationTodo, Long> {

	Optional<CelebrationTodo> findByCelebratedIdAndKindAndYearAndTask(Long celebratedId, String kind, Integer year, String task);

	List<CelebrationTodo> findByDateGreaterThanEqual(LocalDate from);

	Optional<CelebrationTodo> findByTodoId(Long todoId);
}
