package com.scheduler.worker.controller;

import com.scheduler.worker.entity.Worker;
import com.scheduler.worker.repository.WorkerRepository;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/workers")
@RequiredArgsConstructor
@Tag(name = "Workers")
public class WorkerController {

    private final WorkerRepository workerRepository;

    @GetMapping
    public List<Worker> list() {
        return workerRepository.findAll();
    }

    @GetMapping("/online")
    public List<Worker> online() {
        return workerRepository.findByStatus(Worker.WorkerStatus.ONLINE);
    }
}
