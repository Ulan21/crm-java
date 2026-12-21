package kz.signtech.crm.product;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.product.ProductDtos.ProductDto;
import kz.signtech.crm.product.ProductDtos.ProductRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Каталог")
@RestController
@RequestMapping("/api/products")
@PreAuthorize("hasAuthority('SECTION_PRODUCTS')")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<ProductDto> search(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "true") boolean onlyActive,
            @PageableDefault(size = 50, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
        return service.search(q, onlyActive, pageable);
    }

    @GetMapping("/{id}")
    public ProductDto get(@PathVariable long id) {
        return service.getDto(id);
    }

    /** Цены и ассортимент меняют только администратор и руководитель. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'HEAD')")
    public ProductDto create(@Valid @RequestBody ProductRequest req) {
        return service.create(req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'HEAD')")
    public ProductDto update(@PathVariable long id, @Valid @RequestBody ProductRequest req) {
        return service.update(id, req);
    }
}
