package com.exchange.admin.bff.ledger;

import com.exchange.admin.bff.common.paging.Chunk;
import com.exchange.admin.bff.ledger.dto.LedgerViews.Row;
import com.exchange.wallet.ledger.LedgerEntryType;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/ledger")
public class LedgerController {

    private final LedgerService service;

    public LedgerController(LedgerService service) {
        this.service = service;
    }

    @GetMapping
    public Chunk<Row> list(@RequestParam(required = false) String customer, @RequestParam(required = false) String asset,
                           @RequestParam(required = false) LedgerEntryType type,
                           @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.list(customer, asset, type, from, to, page, size);
    }
}
