package com.volttrack.service;

import com.volttrack.entity.Transaction;
import com.volttrack.exception.ApiException;
import com.volttrack.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service @RequiredArgsConstructor
public class TransactionService {
    private final TransactionRepository repo;
    private final ActivityService activity;

    public List<Transaction> list(Transaction.PaymentStatus status) {
        return status == null ? repo.findAllByOrderByCreatedAtDesc() : repo.findByPaymentStatusOrderByCreatedAtDesc(status);
    }
    public Transaction get(Long id) { return repo.findById(id).orElseThrow(() -> ApiException.notFound("Transaction " + id)); }

    /** Simulated payment gateway: succeeds unless simulateFailure is requested. FAILED payments can be retried. */
    @Transactional
    public Transaction pay(Long id, boolean simulateFailure, String user) {
        Transaction t = get(id);
        if (t.getPaymentStatus() == Transaction.PaymentStatus.PAID) throw ApiException.conflict("Transaction is already paid");
        if (simulateFailure) {
            t.setPaymentStatus(Transaction.PaymentStatus.FAILED);
        } else {
            t.setPaymentStatus(Transaction.PaymentStatus.PAID);
            t.setPaidAt(LocalDateTime.now());
        }
        activity.log("PAYMENT", t.getTxnRef() + " payment " + t.getPaymentStatus().name().toLowerCase(), user);
        return repo.save(t);
    }
}
