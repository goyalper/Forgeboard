package in.forgesoft.forgeboard.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.repo.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Authenticator-app codes and single-use recovery codes. */
@Service
public class TwoFactorService {
    private static final int RECOVERY_CODES = 10;
    private static final int MAX_FAILURES = 5;
    private static final Duration LOCKOUT = Duration.ofMinutes(15);
    // No 0/O, 1/I/L: these codes get copied from paper.
    private static final String RECOVERY_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private record Attempts(int count, Instant last) {}

    private final AppUserRepository users;
    /** Failed codes per account, so opening new sessions does not give more guesses. Kept in memory, like field locks. */
    private final Map<Long, Attempts> attempts = new ConcurrentHashMap<>();

    public TwoFactorService(AppUserRepository users) {
        this.users = users;
    }

    public String setupUri(AppUser user, String secret) {
        return "otpauth://totp/ForgeBoard:" + encode(user.getEmail()) + "?secret=" + secret + "&issuer=ForgeBoard";
    }

    /** Drawn here rather than by an online QR service, which would learn the secret. */
    public String qrSvg(String text) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0);
            StringBuilder path = new StringBuilder();
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    if (matrix.get(x, y)) path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                }
            }
            return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + matrix.getWidth() + " " + matrix.getHeight()
                    + "\" shape-rendering=\"crispEdges\" role=\"img\" aria-label=\"QR code for your authenticator app\"><path fill=\"#000\" d=\"" + path + "\"/></svg>";
        } catch (WriterException e) {
            throw new IllegalStateException("Could not draw the QR code.", e);
        }
    }

    /** Turns two-factor on once the user proves their app works, and returns the recovery codes. */
    public List<String> enable(AppUser user, String secret, String code) {
        long step = Totp.matchingStep(secret, digits(code));
        if (step < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That code didn't match. Check your phone's clock and enter the newest code.");
        List<String> codes = newRecoveryCodes();
        user.setTotpSecret(secret);
        user.setLastTotpStep(step);
        user.setRecoveryCodes(hashAll(codes));
        users.save(user);
        return codes;
    }

    public void disable(AppUser user) {
        user.setTotpSecret(null);
        user.setLastTotpStep(null);
        user.setRecoveryCodes(null);
        users.save(user);
    }

    public List<String> replaceRecoveryCodes(AppUser user) {
        List<String> codes = newRecoveryCodes();
        user.setRecoveryCodes(hashAll(codes));
        users.save(user);
        return codes;
    }

    public int recoveryCodesLeft(AppUser user) {
        return hashes(user).size();
    }

    public enum Result { REJECTED, APP_CODE, RECOVERY_CODE }

    /**
     * Uses up an authenticator or recovery code.
     *
     * @throws ResponseStatusException 429 after too many wrong codes for this account
     */
    public Result use(Long userId, String input) {
        // Counted before checking, so parallel guesses cannot slip past the limit.
        Attempts now = attempts.compute(userId, (id, old) ->
                old == null || old.last().plus(LOCKOUT).isBefore(Instant.now()) ? new Attempts(1, Instant.now())
                        : old.count() > MAX_FAILURES ? old : new Attempts(old.count() + 1, Instant.now()));
        if (now.count() > MAX_FAILURES) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many incorrect codes. Try again in 15 minutes.");
        }
        AppUser user = users.findById(userId).orElseThrow();
        Result result = check(user, input == null ? "" : input);
        if (result != Result.REJECTED) attempts.remove(userId);
        return result;
    }

    private Result check(AppUser user, String input) {
        if (!user.hasTwoFactor()) return Result.REJECTED;
        String digits = digits(input);
        if (digits.matches("[0-9]{6}")) {
            long step = Totp.matchingStep(user.getTotpSecret(), digits);
            return step >= 0 && users.useTotpStep(user.getId(), step) == 1 ? Result.APP_CODE : Result.REJECTED;
        }
        List<String> hashes = new ArrayList<>(hashes(user));
        if (!hashes.remove(hash(input))) return Result.REJECTED;
        return users.replaceRecoveryCodes(user.getId(), user.getRecoveryCodes(), String.join(",", hashes)) == 1
                ? Result.RECOVERY_CODE : Result.REJECTED;
    }

    private static List<String> newRecoveryCodes() {
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            StringBuilder code = new StringBuilder();
            for (int c = 0; c < 12; c++) {
                if (c > 0 && c % 4 == 0) code.append('-');
                code.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
            }
            codes.add(code.toString());
        }
        return codes;
    }

    private static List<String> hashes(AppUser user) {
        String stored = user.getRecoveryCodes();
        return stored == null || stored.isEmpty() ? List.of() : List.of(stored.split(","));
    }

    private static String hashAll(List<String> codes) {
        return String.join(",", codes.stream().map(TwoFactorService::hash).toList());
    }

    /** A fast hash is enough: the codes are random, not chosen by a person. */
    private static String hash(String code) {
        try {
            String normal = code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normal.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String digits(String code) {
        return code == null ? "" : code.replaceAll("\\s", "");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
