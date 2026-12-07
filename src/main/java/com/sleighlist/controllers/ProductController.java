package com.sleighlist.controllers;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.sleighlist.services.Fmt;
import com.sleighlist.services.ListService;
import com.sleighlist.services.ProductService;
import com.sleighlist.services.UserService;

import jakarta.servlet.http.HttpServletRequest;

/** /products: browse and filter the catalog, add items to a list. */
@Controller
public class ProductController extends BaseController {

    private final ProductService products;
    private final ListService lists;

    @Autowired
    public ProductController(UserService userService, ProductService products, ListService lists) {
        super(userService);
        this.products = products;
        this.lists = lists;
    }

    @GetMapping("/products")
    public String browse(@RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "category", required = false) String category,
            @RequestParam(name = "min", required = false) String min,
            @RequestParam(name = "max", required = false) String max,
            @RequestParam(name = "rating", required = false) String rating,
            @RequestParam(name = "bestseller", required = false) String bestseller,
            @RequestParam(name = "sort", required = false, defaultValue = "rating") String sort,
            @RequestParam(name = "page", required = false, defaultValue = "1") int page,
            HttpServletRequest request, Model model) throws SQLException {
        ProductService.Filter f = new ProductService.Filter();
        f.q = q;
        f.categoryId = parseIntOrNull(category);
        f.min = money(min);
        f.max = money(max);
        f.minStars = money(rating);
        f.bestsellerOnly = "true".equals(bestseller);
        f.sort = sort;
        page = Math.max(1, page);

        ProductService.Page result = products.search(f, page);
        int pages = Math.max(1, (result.total + ProductService.PAGE_SIZE - 1) / ProductService.PAGE_SIZE);

        List<Map<String, Object>> categories = products.categories();
        for (Map<String, Object> c : categories) {
            c.put("selected", f.categoryId != null && Fmt.num(c.get("c_id")) == f.categoryId);
        }
        model.addAttribute("categories", categories);
        model.addAttribute("q", q);
        model.addAttribute("min", min);
        model.addAttribute("max", max);
        model.addAttribute("rating" + (rating == null || rating.isBlank() ? "Any" : rating.replace(".", "")), true);
        model.addAttribute("bestseller", f.bestsellerOnly);
        model.addAttribute("sort" + sort.replace("-", ""), true);

        model.addAttribute("products", result.rows);
        model.addAttribute("total", String.format("%,d", result.total));
        model.addAttribute("noResults", result.total == 0);
        model.addAttribute("from", result.total == 0 ? 0 : (page - 1) * ProductService.PAGE_SIZE + 1);
        model.addAttribute("to", Math.min(result.total, page * ProductService.PAGE_SIZE));
        model.addAttribute("page", page);
        model.addAttribute("pages", pages);
        if (page > 1) model.addAttribute("prevUrl", pageUrl(page - 1));
        if (page < pages) model.addAttribute("nextUrl", pageUrl(page + 1));
        model.addAttribute("catalogSize", String.format("%,d", products.productCount()));

        addListChoices(model, lists.listsFor(me()), here(request));
        model.addAttribute("navBrowse", true);
        model.addAttribute("title", "Browse gifts");
        return "products";
    }

    static void addListChoices(Model model, List<Map<String, Object>> myLists, String returnTo) {
        model.addAttribute("myLists", myLists);
        model.addAttribute("hasLists", !myLists.isEmpty());
        model.addAttribute("returnTo", returnTo);
    }

    private static String pageUrl(int page) {
        return ServletUriComponentsBuilder.fromCurrentRequest().replaceQueryParam("page", page)
                .build().toUriString().replaceFirst("^https?://[^/]+", "");
    }

    private static BigDecimal money(String s) {
        try {
            return s == null || s.isBlank() ? null : new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
