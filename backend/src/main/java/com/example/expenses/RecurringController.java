package com.example.expenses;

import com.example.expenses.Dtos.RecurringRequest;
import com.example.expenses.Dtos.RecurringResponse;
import com.example.expenses.Dtos.RecurringUpdateRequest;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/recurring")
@SecurityRequirement(name = "bearerAuth")
public class RecurringController {

    private final RecurringService service;

    public RecurringController(RecurringService service) {
        this.service = service;
    }

    @GetMapping
    public List<RecurringResponse> list(@AuthenticationPrincipal Long userId) {
        return service.list(userId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecurringResponse create(@AuthenticationPrincipal Long userId, @Valid @RequestBody RecurringRequest req) {
        return service.create(userId, req);
    }

    @PutMapping("/{id}")
    public RecurringResponse update(@AuthenticationPrincipal Long userId, @PathVariable Long id,
                                    @Valid @RequestBody RecurringUpdateRequest req) {
        return service.update(userId, id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        service.delete(userId, id);
    }
}
