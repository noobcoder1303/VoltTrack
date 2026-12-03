package com.volttrack.service;

import com.volttrack.entity.ActivityLog;
import com.volttrack.repository.ActivityLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;

@Service @RequiredArgsConstructor
public class ActivityService {
    private final ActivityLogRepository repo;
    public void log(String type, String message, String user) {
        ActivityLog a = new ActivityLog();
        a.setType(type); a.setMessage(message); a.setPerformedBy(user);
        repo.save(a);
    }
    public List<ActivityLog> latest() { return repo.findTop8ByOrderByCreatedAtDesc(); }
}
