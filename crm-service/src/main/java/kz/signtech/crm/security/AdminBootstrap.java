package kz.signtech.crm.security;

import java.security.SecureRandom;
import java.util.Base64;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.manager.ManagerRepository;
import kz.signtech.crm.manager.Role;
import kz.signtech.crm.manager.RoleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * На пустой базе создаёт первого администратора. Пароль берётся из ADMIN_PASSWORD,
 * а если он не задан — генерируется и один раз печатается в лог.
 */
@Component
class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final ManagerRepository managers;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final BootstrapProperties props;

    AdminBootstrap(ManagerRepository managers, RoleRepository roles, PasswordEncoder passwordEncoder,
            BootstrapProperties props) {
        this.managers = managers;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (managers.count() > 0) {
            return;
        }
        String password = props.adminPassword();
        boolean generated = password == null || password.isBlank();
        if (generated) {
            byte[] random = new byte[12];
            new SecureRandom().nextBytes(random);
            password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        }
        Role admin = roles.findByCode(Role.ADMIN).orElseThrow();
        managers.save(new Manager(props.adminLogin(), passwordEncoder.encode(password), "Администратор", admin, null));
        if (generated) {
            log.warn("Создан администратор «{}» с паролем {} — смените его после входа", props.adminLogin(), password);
        } else {
            log.info("Создан администратор «{}»", props.adminLogin());
        }
    }

    @ConfigurationProperties("crm.bootstrap")
    record BootstrapProperties(String adminLogin, String adminPassword) {
    }
}
