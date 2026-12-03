package com.volttrack.controller;

import com.volttrack.entity.ActivityLog;
import com.volttrack.service.ActivityService;
import com.volttrack.service.DashboardService;
import com.volttrack.service.NetworkStateService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController @RequestMapping("/api") @RequiredArgsConstructor
public class DashboardController {
    private final DashboardService dashboard;
    private final ActivityService activity;
    private final NetworkStateService network;

    @GetMapping("/dashboard") public Map<String, Object> dashboard() { return dashboard.build(); }
    @GetMapping("/activity") public List<ActivityLog> activity() { return activity.latest(); }
    /** Live view of the static members (Settings page). */
    @GetMapping("/network") public Map<String, Object> network() { return network.state(); }
    /** Rebuild static counters from MySQL. */
    @PostMapping("/network/reconcile") public Map<String, Object> reconcile() { network.reconcile(); return network.state(); }
}
