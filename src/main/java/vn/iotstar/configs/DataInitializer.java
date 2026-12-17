package vn.iotstar.configs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import vn.iotstar.entity.User;
import vn.iotstar.repository.UserRepository;

/**
 * Tao tai khoan demo neu chua co (mat khau lay tu bien moi truong DEMO_USER_PASSWORD)
 * va gan anh mac dinh cho ban ghi cu co images = NULL.
 */
@Component
public class DataInitializer implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    public static final String DEMO_EMAIL = "nguyenhoangphuongnhu12@gmail.com";
    public static final String DEMO_NAME = "Nguyễn Hoàng Phương Như";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String demoPassword;

    public DataInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder,
            @Value("${app.demo.password:}") String demoPassword) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {
        int fixed = userRepository.fillMissingImages(User.DEFAULT_IMAGE);
        if (fixed > 0) {
            log.info("Da gan anh mac dinh cho {} nguoi dung", fixed);
        }
        if (demoPassword.isBlank() || userRepository.existsByEmail(DEMO_EMAIL)) {
            return;
        }
        User user = new User();
        user.setFullName(DEMO_NAME);
        user.setEmail(DEMO_EMAIL);
        user.setPassword(passwordEncoder.encode(demoPassword));
        user.setImages(User.DEFAULT_IMAGE);
        userRepository.save(user);
        log.info("Da tao tai khoan demo {}", DEMO_EMAIL);
    }
}
