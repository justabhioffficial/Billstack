import React, { useState, useEffect, useRef } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { AlertCircle, ArrowRight, CheckCircle2, RefreshCw, Eye, EyeOff, Check, X } from 'lucide-react';
import { useAuth } from '../../contexts/AuthContext';
import { authApi, getErrorMessage, referralApi } from '../../services/api';
import { analytics } from '../../services/analytics';
import { PROFESSIONS_LIST } from '../../utils/professionCategories';
import { getPasswordRequirements, isValidEmail, validatePassword } from '../../utils/passwordValidation';
import {
  isFirebaseEnabled,
  firebaseRegisterWithEmail,
  firebaseSignInWithGoogle,
  firebaseResendVerificationEmail,
  firebaseReloadAndGetVerifiedToken,
  getFirebaseErrorMessage,
} from '../../config/firebase';

export const RegisterPage: React.FC = () => {
  const [step, setStep] = useState<'form' | 'verify'>('form');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [businessType, setBusinessType] = useState('Software Developer');
  const [customProfession, setCustomProfession] = useState('');
  const [otp, setOtp] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [successMsg, setSuccessMsg] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [resendTimer, setResendTimer] = useState(0);
  const submitLockRef = useRef(false);

  const { register, setSession } = useAuth();
  const navigate = useNavigate();

  useEffect(() => {
    if (step !== 'verify' || resendTimer <= 0) return;
    const interval = window.setInterval(() => {
      setResendTimer((prev) => Math.max(0, prev - 1));
    }, 1000);
    return () => window.clearInterval(interval);
  }, [step, resendTimer]);

  const professions = PROFESSIONS_LIST;
  const passwordReqs = getPasswordRequirements(password);
  const canResend = resendTimer === 0;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitLockRef.current) return;
    setError(null);
    setSuccessMsg(null);

    const trimmedName = name.trim();
    const trimmedEmail = email.trim();
    if (!trimmedName) {
      setError('Please enter your full name.');
      return;
    }
    if (!trimmedEmail || !isValidEmail(trimmedEmail)) {
      setError('Please enter a valid email address.');
      return;
    }
    const pwdError = validatePassword(password);
    if (pwdError) {
      setError(pwdError);
      return;
    }
    if (password !== confirmPassword) {
      setError('Passwords do not match.');
      return;
    }
    if (businessType === 'Other / Custom Profession' && !customProfession.trim()) {
      setError('Please specify your profession or business type.');
      return;
    }

    submitLockRef.current = true;
    setIsSubmitting(true);

    try {
      const finalBusinessType =
        businessType === 'Other / Custom Profession' ? customProfession.trim() : businessType;

      if (isFirebaseEnabled) {
        await firebaseRegisterWithEmail(trimmedName, trimmedEmail, password);
        analytics.trackSignup('firebase_email');
        setStep('verify');
        setResendTimer(30);
        setSuccessMsg('Account created! We sent a verification link to your email. Click it, then return here.');
        return;
      }

      const authData = await register({
        name: trimmedName,
        email: trimmedEmail,
        password,
        businessType: finalBusinessType,
        country: 'India',
        currency: 'INR',
      });

      analytics.trackSignup('email');

      const searchParams = new URLSearchParams(window.location.search);
      const refCode = searchParams.get('ref');
      if (refCode) {
        try {
          await referralApi.trackReferral(refCode);
        } catch {
          // Referral tracking failure should not block signup
        }
      }

      if (authData?.accessToken) {
        navigate('/onboarding', { replace: true });
      } else {
        setStep('verify');
        setResendTimer(30);
        setSuccessMsg('Account created! Please enter the 6-digit verification code sent to your email.');
      }
    } catch (err: any) {
      setError(isFirebaseEnabled ? getFirebaseErrorMessage(err, 'Registration failed. Please try again.') : getErrorMessage(err, 'Registration failed. Please try again.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleGoogleSignUp = async () => {
    if (submitLockRef.current) return;
    setError(null);
    setSuccessMsg(null);
    submitLockRef.current = true;
    setIsSubmitting(true);
    try {
      const fbUser = await firebaseSignInWithGoogle();
      const idToken = await fbUser.getIdToken(true);
      const finalBusinessType =
        businessType === 'Other / Custom Profession' ? (customProfession.trim() || 'Other Small Business') : businessType;
      const res = await authApi.firebaseLogin({
        idToken,
        name: fbUser.displayName || undefined,
        businessType: finalBusinessType,
        country: 'India',
        currency: 'INR',
      });
      if (!res.data?.success || !res.data.data?.accessToken) {
        throw new Error(res.data?.message || 'Unable to sign up with Google.');
      }
      setSession(res.data.data);
      analytics.trackSignup('firebase_google');
      navigate('/onboarding', { replace: true });
    } catch (err: any) {
      setError(getFirebaseErrorMessage(err, 'Google sign-up failed.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleCheckFirebaseVerified = async () => {
    if (submitLockRef.current) return;
    setError(null);
    submitLockRef.current = true;
    setIsSubmitting(true);
    try {
      const idToken = await firebaseReloadAndGetVerifiedToken();
      if (!idToken) {
        setError('Your email is not verified yet. Please click the verification link in your inbox (check Spam too) and try again.');
        return;
      }
      const finalBusinessType =
        businessType === 'Other / Custom Profession' ? (customProfession.trim() || 'Other Small Business') : businessType;
      const res = await authApi.firebaseLogin({
        idToken,
        name: name.trim() || undefined,
        businessType: finalBusinessType,
        country: 'India',
        currency: 'INR',
      });
      if (!res.data?.success || !res.data.data?.accessToken) {
        throw new Error('Unable to activate account right now. Please try again.');
      }
      setSession(res.data.data);
      const searchParams = new URLSearchParams(window.location.search);
      const refCode = searchParams.get('ref');
      if (refCode) {
        try { await referralApi.trackReferral(refCode); } catch {}
      }
      navigate('/onboarding', { replace: true });
    } catch (err: any) {
      setError(getFirebaseErrorMessage(err, 'Unable to verify account right now.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleVerifyOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitLockRef.current) return;
    setError(null);

    if (!/^[0-9]{6}$/.test(otp.trim())) {
      setError('Please enter a valid 6-digit verification code.');
      return;
    }

    submitLockRef.current = true;
    setIsSubmitting(true);

    try {
      const res = await authApi.verifyRegistrationOtp({ email: email.trim(), otp: otp.trim() });
      if (res.data?.success && res.data.data?.accessToken) {
        setSession(res.data.data);
        navigate('/onboarding', { replace: true });
      } else {
        setError('Unable to verify account right now. Please try again.');
      }
    } catch (err: any) {
      setError(getErrorMessage(err, 'Invalid or expired verification code. Please try again.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleResendOtp = async () => {
    if (!canResend || submitLockRef.current) return;
    setError(null);
    setSuccessMsg(null);
    submitLockRef.current = true;
    try {
      if (isFirebaseEnabled) {
        await firebaseResendVerificationEmail();
        setSuccessMsg('Verification link resent! Please check your inbox and Spam folder.');
        setResendTimer(30);
        return;
      }
      await authApi.resendOtp({ email: email.trim(), purpose: 'REGISTRATION_VERIFICATION' });
      setSuccessMsg('A new verification code has been sent to your email.');
      setResendTimer(30);
    } catch (err: any) {
      setError(isFirebaseEnabled ? getFirebaseErrorMessage(err) : getErrorMessage(err, 'Unable to resend verification code.'));
    } finally {
      submitLockRef.current = false;
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col justify-center py-12 sm:px-6 lg:px-8 font-sans">
      <div className="sm:mx-auto sm:w-full sm:max-w-md text-center">
        <Link to="/" className="inline-flex items-center justify-center gap-2 mb-4">
          <img src="/logo.png" alt="Dhanvarya Logo" className="h-16 sm:h-20 w-auto object-contain" />
        </Link>
        <h2 className="text-2xl font-bold text-slate-900">
          {step === 'form' ? 'Create your free Dhanvarya account' : 'Verify Email Address'}
        </h2>
        <p className="mt-1 text-sm text-slate-600">
          Already have an account?{' '}
          <Link to="/login" className="font-semibold text-brand-600 hover:text-brand-700">
            Sign in
          </Link>
        </p>
      </div>

      <div className="mt-8 sm:mx-auto sm:w-full sm:max-w-md">
        <div className="bg-white py-8 px-4 shadow-sm border border-slate-200 sm:rounded-xl sm:px-10">
          {error && (
            <div role="alert" className="mb-4 p-3 bg-rose-50 border border-rose-200 rounded-lg text-rose-800 text-xs flex items-center gap-2">
              <AlertCircle className="w-4 h-4 shrink-0 text-rose-600" />
              <span>{error}</span>
            </div>
          )}

          {successMsg && (
            <div role="status" className="mb-4 p-3 bg-emerald-50 border border-emerald-200 rounded-lg text-emerald-800 text-xs flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 shrink-0 text-emerald-600" />
              <span>{successMsg}</span>
            </div>
          )}

          {step === 'form' ? (
            <form className="space-y-4" onSubmit={handleSubmit} noValidate>
              <div>
                <label htmlFor="reg-name" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                  Full Name
                </label>
                <input
                  id="reg-name"
                  type="text"
                  required
                  autoComplete="name"
                  maxLength={120}
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  placeholder="Abhishek Sharma"
                  className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-sm focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                />
              </div>

              <div>
                <label htmlFor="reg-email" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                  Email Address
                </label>
                <input
                  id="reg-email"
                  type="email"
                  required
                  autoComplete="email"
                  maxLength={255}
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-sm focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                />
              </div>

              <div>
                <label htmlFor="reg-business-type" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                  Profession / Business Type
                </label>
                <select
                  id="reg-business-type"
                  value={businessType}
                  onChange={(e) => setBusinessType(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-sm focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 font-medium"
                >
                  {professions.map((p) => (
                    <option key={p} value={p}>{p}</option>
                  ))}
                  <option value="Other / Custom Profession">+ Other / Write Custom Profession</option>
                </select>
                {businessType === 'Other / Custom Profession' && (
                  <input
                    type="text"
                    required
                    maxLength={100}
                    value={customProfession}
                    onChange={(e) => setCustomProfession(e.target.value)}
                    placeholder="e.g. Architect, Event Planner, Fitness Coach..."
                    className="mt-2 w-full px-3.5 py-2 bg-white border border-brand-400 rounded-lg text-xs font-semibold text-slate-800 focus:outline-none focus:ring-2 focus:ring-brand-500"
                  />
                )}
              </div>

              <div>
                <label htmlFor="reg-password" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                  Password
                </label>
                <div className="relative">
                  <input
                    id="reg-password"
                    type={showPassword ? 'text' : 'password'}
                    required
                    autoComplete="new-password"
                    minLength={8}
                    maxLength={72}
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="Create a strong password"
                    className="w-full pl-3.5 pr-10 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-sm focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                    className="absolute inset-y-0 right-0 pr-3 flex items-center text-slate-400 hover:text-slate-600"
                  >
                    {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>

                {password.length > 0 && (
                  <ul className="mt-2 space-y-1 text-[11px]">
                    {passwordReqs.map((req) => (
                      <li key={req.label} className={`flex items-center gap-1.5 ${req.met ? 'text-emerald-700' : 'text-slate-500'}`}>
                        {req.met ? <Check className="w-3 h-3 text-emerald-600" /> : <X className="w-3 h-3 text-slate-400" />}
                        {req.label}
                      </li>
                    ))}
                  </ul>
                )}
              </div>

              <div>
                <label htmlFor="reg-confirm-password" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                  Confirm Password
                </label>
                <div className="relative">
                  <input
                    id="reg-confirm-password"
                    type={showConfirmPassword ? 'text' : 'password'}
                    required
                    autoComplete="new-password"
                    maxLength={72}
                    value={confirmPassword}
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    placeholder="Re-enter your password"
                    className="w-full pl-3.5 pr-10 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-sm focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                  />
                  <button
                    type="button"
                    onClick={() => setShowConfirmPassword((prev) => !prev)}
                    aria-label={showConfirmPassword ? 'Hide confirm password' : 'Show confirm password'}
                    className="absolute inset-y-0 right-0 pr-3 flex items-center text-slate-400 hover:text-slate-600"
                  >
                    {showConfirmPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>
              </div>

              <button
                type="submit"
                disabled={isSubmitting}
                className="w-full mt-2 py-2.5 px-4 bg-brand-600 hover:bg-brand-700 disabled:opacity-60 text-white font-semibold text-sm rounded-lg shadow-sm transition-colors flex items-center justify-center gap-2"
              >
                {isSubmitting ? (
                  <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin"></div>
                ) : (
                  <>
                    Create My Account
                    <ArrowRight className="w-4 h-4" />
                  </>
                )}
              </button>

              {isFirebaseEnabled && (
                <>
                  <div className="relative my-4">
                    <div className="absolute inset-0 flex items-center"><div className="w-full border-t border-slate-200" /></div>
                    <div className="relative flex justify-center text-xs"><span className="bg-white px-2 text-slate-500">or</span></div>
                  </div>
                  <button
                    type="button"
                    disabled={isSubmitting}
                    onClick={handleGoogleSignUp}
                    className="w-full py-2.5 px-4 bg-white hover:bg-slate-50 border border-slate-300 text-slate-800 font-semibold text-sm rounded-lg shadow-2xs transition-colors flex items-center justify-center gap-2 disabled:opacity-60"
                  >
                    <svg className="w-4 h-4" viewBox="0 0 24 24" aria-hidden="true">
                      <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"/>
                      <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"/>
                      <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"/>
                      <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"/>
                    </svg>
                    Sign up with Google
                  </button>
                </>
              )}
            </form>
          ) : isFirebaseEnabled ? (
            <div className="space-y-4">
              <div className="text-center mb-4">
                <p className="text-xs text-slate-600">
                  We sent a verification link to <span className="font-bold text-slate-900">{email}</span>. Click the link in your inbox (or Spam folder), then click below.
                </p>
              </div>
              <button
                type="button"
                disabled={isSubmitting}
                onClick={handleCheckFirebaseVerified}
                className="w-full py-2.5 px-4 bg-emerald-600 hover:bg-emerald-700 disabled:opacity-50 text-white font-semibold text-sm rounded-lg shadow-sm transition-colors flex items-center justify-center gap-2"
              >
                {isSubmitting ? (
                  <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin"></div>
                ) : (
                  <>
                    I&apos;ve Verified — Continue
                    <CheckCircle2 className="w-4 h-4" />
                  </>
                )}
              </button>
              <div className="pt-2 text-center">
                <button
                  type="button"
                  onClick={handleResendOtp}
                  disabled={!canResend}
                  className="inline-flex items-center gap-1.5 text-xs font-semibold text-brand-600 hover:text-brand-700 disabled:text-slate-400"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  {canResend ? 'Resend Verification Link' : `Resend available in ${resendTimer}s`}
                </button>
              </div>
            </div>
          ) : (
            <form className="space-y-4" onSubmit={handleVerifyOtp} noValidate>
              <div className="text-center mb-4">
                <p className="text-xs text-slate-600">
                  We have sent a 6-digit verification code to <span className="font-bold text-slate-900">{email}</span>.
                </p>
              </div>

              <div>
                <label htmlFor="reg-otp" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1 text-center">
                  Enter 6-Digit Verification Code
                </label>
                <input
                  id="reg-otp"
                  type="text"
                  inputMode="numeric"
                  required
                  maxLength={6}
                  autoComplete="one-time-code"
                  value={otp}
                  onChange={(e) => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                  placeholder="123456"
                  className="w-full px-3.5 py-3 bg-slate-50 border border-slate-300 rounded-lg text-center font-mono text-lg font-bold tracking-widest focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                />
              </div>

              <button
                type="submit"
                disabled={isSubmitting || otp.length !== 6}
                className="w-full py-2.5 px-4 bg-emerald-600 hover:bg-emerald-700 disabled:opacity-50 text-white font-semibold text-sm rounded-lg shadow-sm transition-colors flex items-center justify-center gap-2"
              >
                {isSubmitting ? (
                  <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin"></div>
                ) : (
                  <>
                    Verify & Activate Account
                    <CheckCircle2 className="w-4 h-4" />
                  </>
                )}
              </button>

              <div className="pt-2 text-center">
                <button
                  type="button"
                  onClick={handleResendOtp}
                  disabled={!canResend}
                  className="inline-flex items-center gap-1.5 text-xs font-semibold text-brand-600 hover:text-brand-700 disabled:text-slate-400"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  {canResend ? 'Resend Code' : `Resend available in ${resendTimer}s`}
                </button>
              </div>
            </form>
          )}
        </div>
      </div>
    </div>
  );
};
