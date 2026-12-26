package com.grove.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.grove.Domain.TodoTransfer;

@Repository
public interface TodoTransferRepository extends JpaRepository<TodoTransfer, Long> {

	List<TodoTransfer> findByTodoIdOrderByIdAsc(Long todoId);

	List<TodoTransfer> findAllByOrderByIdDesc();
}
