package com.codepath.gamification.api;

import com.codepath.gamification.domain.service.WalletLedgerService;
import com.codepath.gamification.domain.service.WalletLedgerService.LedgerEntryView;
import com.codepath.gamification.domain.service.WalletLedgerService.WalletView;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/gamification")
public class WalletController {

    private final WalletLedgerService walletLedgerService;

    public WalletController(WalletLedgerService walletLedgerService) {
        this.walletLedgerService = walletLedgerService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "ms-gamification");
    }

    @GetMapping("/courses/{courseId}/wallet")
    public WalletView getWallet(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestParam(required = false) UUID studentUserId
    ) {
        return walletLedgerService.getWallet(courseId, studentUserId, actor);
    }

    @GetMapping("/courses/{courseId}/ledger")
    public List<LedgerEntryView> listLedger(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor,
            @PathVariable UUID courseId,
            @RequestParam(required = false) UUID studentUserId
    ) {
        return walletLedgerService.listLedger(courseId, studentUserId, actor);
    }

    @GetMapping("/enrollments/wallets")
    public List<WalletView> listMyWallets(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return walletLedgerService.listMyWallets(actor);
    }
}
