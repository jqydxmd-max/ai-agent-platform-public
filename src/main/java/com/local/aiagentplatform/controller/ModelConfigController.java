package com.local.aiagentplatform.controller;

import com.local.aiagentplatform.model.ModelConfig;
import com.local.aiagentplatform.model.ModelConfigRequest;
import com.local.aiagentplatform.model.ModelConfigResponse;
import com.local.aiagentplatform.service.ModelConfigService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/model-configs")
public class ModelConfigController {

    private final ModelConfigService modelConfigService;

    public ModelConfigController(ModelConfigService modelConfigService) {
        this.modelConfigService = modelConfigService;
    }

    @GetMapping
    public List<ModelConfigResponse> findAll() {
        return modelConfigService.findAll().stream()
                .map(ModelConfigResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public ModelConfigResponse findById(@PathVariable String id) {
        return ModelConfigResponse.from(modelConfigService.getById(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ModelConfigResponse create(@Valid @RequestBody ModelConfigRequest request) {
        ModelConfig created = modelConfigService.create(request);
        return ModelConfigResponse.from(created);
    }

    @PutMapping("/{id}")
    public ModelConfigResponse update(
            @PathVariable String id,
            @Valid @RequestBody ModelConfigRequest request) {
        return ModelConfigResponse.from(modelConfigService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        modelConfigService.delete(id);
    }
}