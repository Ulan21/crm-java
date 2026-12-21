package kz.signtech.crm.product;

import java.util.Locale;
import kz.signtech.crm.common.error.ConflictException;
import kz.signtech.crm.common.error.NotFoundException;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.product.ProductDtos.ProductDto;
import kz.signtech.crm.product.ProductDtos.ProductRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository products;

    public ProductService(ProductRepository products) {
        this.products = products;
    }

    public PageResponse<ProductDto> search(String q, boolean onlyActive, Pageable pageable) {
        Specification<Product> spec = Specification.unrestricted();
        if (onlyActive) {
            spec = spec.and((root, query, cb) -> cb.isTrue(root.get("active")));
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((root, query, cb) ->
                    cb.or(cb.like(cb.lower(root.get("name")), like), cb.like(cb.lower(root.get("sku")), like)));
        }
        return PageResponse.of(products.findAll(spec, pageable), ProductDto::of);
    }

    public Product get(long id) {
        return products.findById(id).orElseThrow(() -> NotFoundException.of("Товар", id));
    }

    public ProductDto getDto(long id) {
        return ProductDto.of(get(id));
    }

    @Transactional
    public ProductDto create(ProductRequest req) {
        if (products.existsBySkuIgnoreCase(req.sku())) {
            throw new ConflictException("Товар с артикулом " + req.sku() + " уже есть");
        }
        return ProductDto.of(products.save(new Product(req.sku().trim(), req.name().trim(), req.price(), req.unit())));
    }

    @Transactional
    public ProductDto update(long id, ProductRequest req) {
        Product p = get(id);
        if (!p.getSku().equalsIgnoreCase(req.sku())) {
            throw new ConflictException("Артикул менять нельзя — по нему товар связан с 1С и сайтом");
        }
        p.update(req.name().trim(), req.price(), req.unit(), req.active() == null || req.active());
        return ProductDto.of(p);
    }
}
