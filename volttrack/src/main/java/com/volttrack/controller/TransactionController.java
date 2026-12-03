package com.volttrack.controller;

import com.volttrack.entity.Transaction;
import com.volttrack.service.TransactionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/api/transactions") @RequiredArgsConstructor
public class TransactionController {
    private final TransactionService service;
    @GetMapping public List<Transaction> list(@RequestParam(required = false) Transaction.PaymentStatus status) { return service.list(status); }
    @GetMapping("/{id}") public Transaction get(@PathVariable Long id) { return service.get(id); }
    @PostMapping("/{id}/pay") public Transaction pay(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean simulateFailure, Authentication a) {
        return service.pay(id, simulateFailure, a.getName());
    }
}
