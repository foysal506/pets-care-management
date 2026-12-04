# Pets Care Management System - User Accounts

For security, plaintext credentials are no longer stored in this repository.
All user passwords are stored as BCrypt hashes in the database.

- Initial admin password can be set via `INITIAL_ADMIN_PASSWORD` when seeding an empty database.
- Staff accounts (Doctors, Employees, and Rescue Team) should be provisioned by an Administrator via the Admin Panel and updated using the in-app **Change Password** flow.
