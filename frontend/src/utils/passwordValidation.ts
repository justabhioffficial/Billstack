export interface PasswordRequirement {
  label: string;
  met: boolean;
}

export const getPasswordRequirements = (password: string): PasswordRequirement[] => [
  { label: 'At least 8 characters', met: password.length >= 8 },
  { label: 'One uppercase letter (A-Z)', met: /[A-Z]/.test(password) },
  { label: 'One lowercase letter (a-z)', met: /[a-z]/.test(password) },
  { label: 'One number (0-9)', met: /[0-9]/.test(password) },
  { label: 'One special character (!@#$...)', met: /[^A-Za-z0-9\s]/.test(password) },
];

export const validatePassword = (password: string): string | null => {
  if (!password) return 'Password is required.';
  if (password.length < 8) return 'Password must be at least 8 characters long.';
  if (new TextEncoder().encode(password).length > 72) return 'Password must not exceed 72 characters.';
  if (!/[A-Z]/.test(password) || !/[a-z]/.test(password) || !/[0-9]/.test(password) || !/[^A-Za-z0-9\s]/.test(password)) {
    return 'Password must include uppercase, lowercase, a number, and a special character.';
  }
  return null;
};

export const isValidEmail = (email: string): boolean => {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim());
};
