package com.seminarhub.monitoring.mobile.controller;

import com.seminarhub.monitoring.mobile.dto.ViewerStatus;
import com.seminarhub.monitoring.mobile.model.ViewerCountStore;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ViewerController {

    private final ViewerCountStore store;

    @GetMapping("/api/seminars/{seminarId}/viewers")
    public ResponseEntity<ViewerStatus> viewers(@PathVariable("seminarId") long seminarId) {
        int viewerCount = store.viewerCount(seminarId);
        ViewerStatus status = new ViewerStatus(seminarId, true, viewerCount);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(status);
    }
}
