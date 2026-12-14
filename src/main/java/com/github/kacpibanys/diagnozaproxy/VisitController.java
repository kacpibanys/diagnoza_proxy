package com.github.kacpibanys.diagnozaproxy;

import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/visits")
@RequiredArgsConstructor
public class VisitController {
    private final VisitService visitService;

    @GetMapping
    public List<Visit> findAll() {
        return visitService.findAll();
    }

    @GetMapping("/{id}")
    public Visit findById(@PathVariable Long id) {
        return visitService.findById(id);
    }

    @PostMapping("/{id}/booking")
    public Visit book(@PathVariable Long id, @RequestParam String patient) {
        return visitService.bookIfFree(id, patient);
    }

    @PostMapping("/{id}/reschedule")
    public Visit reschedule(@PathVariable Long id,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                            LocalDateTime startsAt) {
        return visitService.reschedule(id, startsAt);
    }
}