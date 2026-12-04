package com.petscare.config;

import com.petscare.entity.*;
import com.petscare.repository.*;
import com.petscare.security.InputValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Seeds essential initial records when starting against an empty database
 * and upgrades any legacy plaintext passwords to BCrypt hashes on startup.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(DataSeeder.class);

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AdminRepository adminRepo;
    @Autowired
    private EmployeeRepository employeeRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private CustomerRepository customerRepo;
    @Autowired
    private ProductRepository productRepo;
    @Autowired
    private MedicineRepository medicineRepo;
    @Autowired
    private AdoptionPetRepository adoptionPetRepo;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        try {
            ensureSchemaColumns();
            migrateLegacyPlaintextPasswords();
            Integer adminId = seedAdmin();
            seedEmployees(adminId);
            seedRescueTeam();
            seedCustomers();
            seedProducts();
            seedMedicines();
            seedAdoptionPets();
        } catch (Exception e) {
            logger.warn("DataSeeder skipped/warn: {}", e.getMessage());
        }
    }

    private void ensureSchemaColumns() {
        ensureColumn("EmergencyApplication", "CustomerID", "INT NULL");
        ensureColumn("Employee", "PasswordChanged", "TINYINT(1) DEFAULT 0");
        ensureColumn("RescueTeam", "PasswordChanged", "TINYINT(1) DEFAULT 0");
        ensureColumn("Customer", "NeedsPasswordSetup", "TINYINT(1) DEFAULT 0");
        renameColumnIfPresent("PaymentConfig", "ConfigID", "id", "INT AUTO_INCREMENT");
    }

    private void migrateLegacyPlaintextPasswords() {
        int migrated = 0;

        for (Admin a : adminRepo.findAll()) {
            if (!InputValidator.isBcryptHash(a.getPassword())) {
                String raw = a.getPassword() != null && !a.getPassword().isBlank()
                        ? a.getPassword()
                        : UUID.randomUUID().toString();
                a.setPassword(passwordEncoder.encode(raw));
                adminRepo.save(a);
                migrated++;
            }
        }

        for (Employee e : employeeRepo.findAll()) {
            if (!InputValidator.isBcryptHash(e.getPassword())) {
                String raw = e.getPassword() != null && !e.getPassword().isBlank()
                        ? e.getPassword()
                        : UUID.randomUUID().toString();
                e.setPassword(passwordEncoder.encode(raw));
                employeeRepo.save(e);
                migrated++;
            }
        }

        for (RescueTeam r : rescueRepo.findAll()) {
            if (!InputValidator.isBcryptHash(r.getPassword())) {
                String raw = r.getPassword() != null && !r.getPassword().isBlank()
                        ? r.getPassword()
                        : UUID.randomUUID().toString();
                r.setPassword(passwordEncoder.encode(raw));
                rescueRepo.save(r);
                migrated++;
            }
        }

        for (Customer c : customerRepo.findAll()) {
            String pw = c.getPassword();
            if (pw != null && pw.startsWith("GOOGLE_AUTH_")) {
                c.setNeedsPasswordSetup(true);
                c.setPassword(passwordEncoder.encode("GOOGLE_" + UUID.randomUUID()));
                customerRepo.save(c);
                migrated++;
            } else if (!InputValidator.isBcryptHash(pw)) {
                String raw = pw != null && !pw.isBlank() ? pw : UUID.randomUUID().toString();
                c.setPassword(passwordEncoder.encode(raw));
                customerRepo.save(c);
                migrated++;
            }
        }

        if (migrated > 0) {
            logger.info("Migrated {} legacy user password(s) to BCrypt hashes.", migrated);
        }
    }

    private boolean hasColumn(String table, String column) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = ? AND LOWER(COLUMN_NAME) = ?",
                Integer.class,
                table.toLowerCase(),
                column.toLowerCase());
        return count != null && count > 0;
    }

    private void renameColumnIfPresent(String table, String oldCol, String newCol, String colType) {
        try {
            if (hasColumn(table, oldCol) && !hasColumn(table, newCol)) {
                jdbcTemplate.execute("ALTER TABLE " + table + " CHANGE COLUMN " + oldCol + " " + newCol + " " + colType);
                logger.info("Renamed {}.{} to {}", table, oldCol, newCol);
            }
        } catch (Exception e) {
            logger.warn("Schema rename warn ({}.{}): {}", table, oldCol, e.getMessage());
        }
    }

    private void ensureColumn(String table, String column, String columnDef) {
        try {
            if (!hasColumn(table, column)) {
                jdbcTemplate.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + columnDef);
                logger.info("Added {} column to {}", column, table);
            }
        } catch (Exception e) {
            logger.warn("Schema check warn ({}.{}): {}", table, column, e.getMessage());
        }
    }

    private Integer seedAdmin() {
        if (adminRepo.count() == 0) {
            String initialAdminPass = System.getenv("INITIAL_ADMIN_PASSWORD");
            if (initialAdminPass == null || initialAdminPass.isBlank()) {
                initialAdminPass = "admin123";
            }
            Admin admin = new Admin();
            admin.setFirstName("Super");
            admin.setLastName("Admin");
            admin.setUsername("admin");
            admin.setPassword(passwordEncoder.encode(initialAdminPass));
            admin.setPhone("01711122233");
            admin.setGender("M");
            admin.setAge(35);
            Admin saved = adminRepo.save(admin);
            logger.info("Seeded default Admin account.");
            return saved.getId();
        }
        return adminRepo.findAll().stream().findFirst().map(Admin::getId).orElse(1);
    }

    private void seedEmployees(Integer adminId) {
        if (employeeRepo.count() > 0) return;
        employeeRepo.saveAll(List.of(
                makeEmp(adminId, "Rupa", "Doctor", "rupa", "1234", "Doctor", "Surgeon", "01911122233", "F", 28, 50000, 8, "Dhaka"),
                makeEmp(adminId, "Farzana", "Chowdhury", "emp1", "pass123", "Doctor", "Dermatologist", "01911100001", "F", 27, 31768, 9, "Mymensingh"),
                makeEmp(adminId, "Sabbir", "Miah", "emp2", "pass123", "Doctor", "Cardiologist", "01911100002", "M", 56, 35435, 11, "Khulna"),
                makeEmp(adminId, "Sajid", "Uddin", "emp3", "pass123", "Doctor", "General Vet", "01911100003", "M", 51, 49673, 7, "Rangpur"),
                makeEmp(adminId, "Arif", "Saha", "emp7", "pass123", "Doctor", "Surgeon", "01911100007", "M", 48, 32756, 7, "Dhaka"),
                makeEmp(adminId, "Tanzim", "Chowdhury", "emp16", "pass123", "Staff", "Management", "01911100016", "M", 47, 78999, 8, "Khulna")
        ));
        logger.info("Seeded default Doctors & Staff");
    }

    private void seedRescueTeam() {
        if (rescueRepo.count() > 0) return;
        rescueRepo.saveAll(List.of(
                makeRescue("Rescue", "One", "rescue_main", "1234", "01611122233", "Dhaka", "Active"),
                makeRescue("Sabrina", "Hasan", "rescue1", "pass123", "01611100001", "Khulna", "Active"),
                makeRescue("Riya", "Chowdhury", "rescue2", "pass123", "01611100002", "Pabna", "Active"),
                makeRescue("Shahadat", "Saha", "rescue3", "pass123", "01611100003", "Satkhira", "Active"),
                makeRescue("Hasan", "Das", "rescue13", "pass123", "01611100013", "Rajshahi", "Active"),
                makeRescue("Farhana", "Chowdhury", "rescue10", "pass123", "01611100010", "Chittagong", "Active")
        ));
        logger.info("Seeded default Rescue Team members");
    }

    private void seedCustomers() {
        if (customerRepo.count() > 0) return;
        customerRepo.saveAll(List.of(
                makeCustomer("Afroza", "Ahmed", "customer1", "pass123", "cust1@example.com", "01811100001", "F"),
                makeCustomer("Tasnim", "Das", "customer2", "pass123", "cust2@example.com", "01811100002", "F"),
                makeCustomer("Sabbir", "Roy", "customer3", "pass123", "cust3@example.com", "01811100003", "M")
        ));
    }

    private void seedProducts() {
        if (productRepo.count() > 0) return;
        productRepo.saveAll(List.of(
                makeProduct("Premium Dog Food", "Food", 980.0, 50, "High quality nutritional dog food"),
                makeProduct("Healthy Cat Kibble", "Food", 760.0, 45, "Balanced protein and vitamins for cats"),
                makeProduct("Bird Seed Mix", "Food", 450.0, 60, "Natural seed mix for pet birds"),
                makeProduct("Pet Grooming Brush", "Accessories", 350.0, 30, "Gentle coat brush for dogs and cats"),
                makeProduct("Cozy Pet Bed", "Accessories", 1650.0, 15, "Soft washable cushion bed for pets")
        ));
    }

    private void seedMedicines() {
        if (medicineRepo.count() > 0) return;
        medicineRepo.saveAll(List.of(
                makeMedicine("Painkiller", "Tablet", "1 tablet twice daily after meal"),
                makeMedicine("Antibiotics", "Capsule", "Every 12 hours for 5 days"),
                makeMedicine("Antiseptic Spray", "Topical", "Apply on clean wound twice daily"),
                makeMedicine("Vitamins", "Syrup", "5ml once daily")
        ));
    }

    private void seedAdoptionPets() {
        if (adoptionPetRepo.count() > 0) return;
        adoptionPetRepo.saveAll(List.of(
                makeAdoptionPet("Bella", "Dog", "Friendly rescued puppy, vaccinated and playful", "Available"),
                makeAdoptionPet("Milo", "Cat", "Calm indoor-friendly ginger cat looking for a home", "Available"),
                makeAdoptionPet("Coco", "Bird", "Healthy rescued lovebird, cheerful and active", "Available")
        ));
    }

    private Employee makeEmp(Integer adminId, String fn, String ln, String un, String pw,
                             String role, String spec, String phone, String gender, int age,
                             int salary, int hours, String loc) {
        Employee e = new Employee();
        e.setAdminId(adminId);
        e.setFirstName(fn);
        e.setLastName(ln);
        e.setUsername(un);
        e.setPassword(passwordEncoder.encode(pw));
        e.setRole(role);
        e.setSpecialty(spec);
        e.setPhone(phone);
        e.setGender(gender);
        e.setAge(age);
        e.setSalary(salary);
        e.setWorkingHours(hours);
        e.setLocation(loc);
        return e;
    }

    private RescueTeam makeRescue(String fn, String ln, String un, String pw, String phone, String loc, String status) {
        RescueTeam r = new RescueTeam();
        r.setFirstName(fn);
        r.setLastName(ln);
        r.setUsername(un);
        r.setPassword(passwordEncoder.encode(pw));
        r.setPhone(phone);
        r.setLocation(loc);
        r.setStatus(status);
        return r;
    }

    private Customer makeCustomer(String fn, String ln, String un, String pw, String email, String phone, String gender) {
        Customer c = new Customer();
        c.setFirstName(fn);
        c.setLastName(ln);
        c.setUsername(un);
        c.setPassword(passwordEncoder.encode(pw));
        c.setEmail(email);
        c.setPhone(phone);
        c.setGender(gender);
        c.setNeedsPasswordSetup(false);
        return c;
    }

    private Product makeProduct(String name, String cat, double price, int qty, String desc) {
        Product p = new Product();
        p.setName(name);
        p.setCategory(cat);
        p.setPrice(price);
        p.setQuantity(qty);
        p.setDescription(desc);
        return p;
    }

    private Medicine makeMedicine(String name, String type, String dosage) {
        Medicine m = new Medicine();
        m.setName(name);
        m.setType(type);
        m.setDosageInfo(dosage);
        return m;
    }

    private AdoptionPet makeAdoptionPet(String name, String cat, String desc, String status) {
        AdoptionPet p = new AdoptionPet();
        p.setName(name);
        p.setCategory(cat);
        p.setDescription(desc);
        p.setStatus(status);
        return p;
    }
}
