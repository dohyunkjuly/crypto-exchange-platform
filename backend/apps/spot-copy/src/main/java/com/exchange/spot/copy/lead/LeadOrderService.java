package com.exchange.spot.copy.lead;

import com.exchange.common.money.Money;
import com.exchange.contracts.spot.v1.OrderAmended;
import com.exchange.copy.leadorder.CopyLeadOrder;
import com.exchange.copy.leadorder.CopyLeadOrderRepository;
import com.exchange.spot.copy.copy.CopyService;
import com.exchange.spot.order.Side;
import java.math.BigInteger;
import java.time.Instant;
import org.springframework.stereotype.Service;

/** Each step is safe to apply twice: a trade by its sequence, an amend by its target, a closing by copiedAt. */
@Service
public class LeadOrderService {

    private final CopyLeadOrderRepository leadOrders;
    private final CopyService copies;

    public LeadOrderService(CopyLeadOrderRepository leadOrders, CopyService copies) {
        this.leadOrders = leadOrders;
        this.copies = copies;
    }

    public void traded(CopyLeadOrder lead, long sequence, long quantity, long quoteQuantity) {
        if (lead.addFill(sequence, quantity, quoteQuantity)) {
            leadOrders.save(lead);
        }
        if (lead.isFilled()) {
            closed(lead);
        }
    }

    public void amended(CopyLeadOrder lead, OrderAmended amended) {
        long amount;
        if (lead.getSide() == Side.SELL) {
            amount = amended.getNewQuantity();
        } else if (amended.hasNewPrice()) {
            amount = Money.multiply(amended.getNewPrice(), amended.getNewQuantity());
        } else {
            return;
        }
        if (amount <= 0 || amount == lead.getAmount()) {
            return;
        }
        long fraction = BigInteger.valueOf(lead.getFraction()).multiply(BigInteger.valueOf(amount))
                .divide(BigInteger.valueOf(lead.getAmount())).min(BigInteger.valueOf(CopyLeadOrder.WHOLE))
                .max(BigInteger.ONE).longValueExact();
        lead.setFraction(fraction);
        lead.setAmount(amount);
        lead.setQuantity(amended.getNewQuantity());
        leadOrders.save(lead);
    }

    /** Marked last, so a copier that stopped halfway copies the rest next time. */
    public void closed(CopyLeadOrder lead) {
        if (lead.getCopiedAt() != null) {
            return;
        }
        if (lead.getFilledQuantity() > 0) {
            copies.copy(lead);
        }
        lead.setCopiedAt(Instant.now());
        leadOrders.save(lead);
    }
}
