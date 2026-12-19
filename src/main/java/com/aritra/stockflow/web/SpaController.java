package com.aritra.stockflow.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * React handles page navigation in the browser. If a user refreshes on /orders, the browser asks
 * the server for /orders, which is not a real file. Forwarding these routes to index.html lets
 * React load and show the right page instead of a 404.
 */
@Controller
public class SpaController {

    @GetMapping({"/login", "/register", "/dashboard", "/products", "/orders"})
    public String forwardToReact() {
        return "forward:/index.html";
    }
}
