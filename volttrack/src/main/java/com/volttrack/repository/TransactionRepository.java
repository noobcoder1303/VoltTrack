package com.volttrack.repository;
import com.volttrack.entity.Transaction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface TransactionRepository extends JpaRepository<Transaction, Long> {
    List<Transaction> findAllByOrderByCreatedAtDesc();
    List<Transaction> findByPaymentStatusOrderByCreatedAtDesc(Transaction.PaymentStatus status);
    List<Transaction> findTop5ByOrderByCreatedAtDesc();
}
