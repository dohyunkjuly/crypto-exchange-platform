package com.exchange.bff.symbol;

import com.exchange.bff.symbol.dto.SymbolView;
import com.exchange.spot.symbol.EnginePresence;
import com.exchange.spot.symbol.SymbolCatalog;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/symbols")
public class SymbolController {

    private final SymbolCatalog catalog;
    private final EnginePresence engines;

    public SymbolController(SymbolCatalog catalog, EnginePresence engines) {
        this.catalog = catalog;
        this.engines = engines;
    }

    @GetMapping
    public List<SymbolView> symbols() {
        return catalog.visible().stream()
                .map(m -> SymbolView.of(m, !engines.isLive(m.commandPartition())))
                .toList();
    }
}
