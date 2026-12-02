package com.example.expenses;

import com.example.expenses.Dtos.CategoryRequest;
import com.example.expenses.Dtos.CategoryResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
@SecurityRequirement(name = "bearerAuth")
public class CategoryController {

    private final CategoryService service;

    public CategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<CategoryResponse> list(@AuthenticationPrincipal Long userId) {
        return service.list(userId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@AuthenticationPrincipal Long userId, @Valid @RequestBody CategoryRequest req) {
        return service.create(userId, req);
    }

    @PutMapping("/{id}")
    public CategoryResponse update(@AuthenticationPrincipal Long userId, @PathVariable Long id,
                                   @Valid @RequestBody CategoryRequest req) {
        return service.update(userId, id, req);
    }

    /** If the category has entries, pass {@code reassignTo} to move them to another category first. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @PathVariable Long id,
                       @RequestParam(required = false) Long reassignTo) {
        service.delete(userId, id, reassignTo);
    }
}
