package com.stay.activity;

import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/trips/{tripId}/activity")
public class ActivityController {

    private final com.stay.trips.TripAccessService access;

    private final ActivityService activityService;

    public ActivityController(ActivityService activityService, com.stay.trips.TripAccessService access) {
        this.activityService = activityService;
        this.access = access;
    }

    @GetMapping
    public List<ActivityEvent> getActivity(@PathVariable UUID tripId) {
        access.requireActive(tripId);
        return activityService.getActivity(tripId);
    }
}
