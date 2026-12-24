import React, { useState, useEffect, useRef } from 'react';
import { Link, useNavigate, useLocation } from 'react-router-dom';
import { AlertCircle, ArrowRight, KeyRound, Mail, CheckCircle2, Eye, EyeOff, RefreshCw } from 'lucide-react';
import { useAuth } from '../../contexts/AuthContext';
import { authApi, getErrorMessage } from '../../services/api';
import { analytics } from '../../services/analytics';
import { isValidEmail } from '../../utils/passwordValidation';
import {
  isFirebaseEnabled,
  firebaseSignInWithEmail,
  firebaseSignInWithGoogle,
  firebaseResendVerificationEmail,
  firebaseReloadAndGetVerifiedToken,
  getFirebaseErrorMessage,
} from '../../config/firebase';

export const LoginPage: React.FC = () => {
  const [loginMode, setLoginMode] = useState<'password' | 'otp' | 'verify-email'>('password');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [otp, setOtp] = useState('');
  const [otpSent, setOtpSent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [infoMsg, setInfoMsg] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [resendTimer, setResendTimer] = useState(0);
  const submitLockRef = useRef(false);

  const { login, setSession } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const fromPath = (location.state as any)?.from?.pathname || '/dashboard';
  const redirectTarget = fromPath.startsWith('/') && !fromPath.startsWith('//') ? fromPath : '/dashboard';

  useEffect(() => {
    if (resendTimer <= 0) return;
    const timer = window.setInterval(() => {
      setResendTimer((prev) => Math.max(0, prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [resendTimer]);

  const switchMode = (mode: 'password' | 'otp') => {
    setLoginMode(mode);
    setError(null);
    setInfoMsg(null);
    setOtp('');
    setOtpSent(false);
  };

  const handlePasswordLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitLockRef.current) return;
    setError(null);
    setInfoMsg(null);

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !isValidEmail(trimmedEmail)) {
      setError('Please enter a valid email address.');
      return;
    }
    if (!password) {
      setError('Please enter your password.');
      return;
    }

    submitLockRef.current = true;
    setIsSubmitting(true);

    try {
      if (isFirebaseEnabled) {
        const fbUser = await firebaseSignInWithEmail(trimmedEmail, password);
        if (!fbUser.emailVerified) {
          setLoginMode('verify-email');
          setResendTimer(30);
          setInfoMsg('Your email is not verified yet. Please click the verification link in your inbox, then click Continue.');
          return;
        }
        const idToken = await fbUser.getIdToken(true);
        const res = await authApi.firebaseLogin({ idToken, name: fbUser.displayName || undefined });
        if (!res.data?.success || !res.data.data?.accessToken) {
          throw new Error(res.data?.message || 'Unable to sign in.');
        }
        setSession(res.data.data);
        analytics.trackLogin('firebase_email');
        navigate(redirectTarget, { replace: true });
        return;
      }

      await login({ email: trimmedEmail, password });
      analytics.trackLogin('email');
      navigate(redirectTarget, { replace: true });
    } catch (err: any) {
      if (isFirebaseEnabled && err?.code?.startsWith?.('auth/')) {
        setError(getFirebaseErrorMessage(err));
      } else {
        const code = err?.response?.data?.code;
        const msg = getErrorMessage(err, 'Invalid email or password.');
        if (code === 'EMAIL_NOT_VERIFIED' || msg.toLowerCase().includes('not verified')) {
          setLoginMode('verify-email');
          setOtp('');
          setResendTimer(30);
          setInfoMsg('Your email is not verified yet. Enter the 6-digit verification code sent to your email.');
        } else {
          setError(msg);
        }
      }
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleGoogleSignIn = async () => {
    if (submitLockRef.current) return;
    setError(null);
    setInfoMsg(null);
    submitLockRef.current = true;
    setIsSubmitting(true);
    try {
      const fbUser = await firebaseSignInWithGoogle();
      const idToken = await fbUser.getIdToken(true);
      const res = await authApi.firebaseLogin({ idToken, name: fbUser.displayName || undefined });
      if (!res.data?.success || !res.data.data?.accessToken) {
        throw new Error(res.data?.message || 'Unable to sign in with Google.');
      }
      setSession(res.data.data);
      analytics.trackLogin('firebase_google');
      navigate(redirectTarget, { replace: true });
    } catch (err: any) {
      setError(getFirebaseErrorMessage(err, 'Google sign-in failed.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleCheckFirebaseVerified = async () => {
    if (submitLockRef.current) return;
    setError(null);
    setInfoMsg(null);
    submitLockRef.current = true;
    setIsSubmitting(true);
    try {
      const idToken = await firebaseReloadAndGetVerifiedToken();
      if (!idToken) {
        setError('Your email is not verified yet. Click the link in your inbox (check Spam too) and try again.');
        return;
      }
      const res = await authApi.firebaseLogin({ idToken });
      if (!res.data?.success || !res.data.data?.accessToken) {
        throw new Error('Unable to complete sign-in.');
      }
      setSession(res.data.data);
      analytics.trackLogin('firebase_email_verified');
      navigate(redirectTarget, { replace: true });
    } catch (err: any) {
      setError(getFirebaseErrorMessage(err, 'Unable to check verification status.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleVerifyPendingEmail = async (e: React.FormEvent) => {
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
        analytics.trackLogin('email_verified');
        navigate(redirectTarget, { replace: true });
      } else {
        setError('Unable to complete verification. Please try again.');
      }
    } catch (err: any) {
      setError(getErrorMessage(err, 'Invalid or expired verification code.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleRequestLoginOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitLockRef.current) return;
    setError(null);
    setInfoMsg(null);

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !isValidEmail(trimmedEmail)) {
      setError('Please enter a valid email address.');
      return;
    }

    submitLockRef.current = true;
    setIsSubmitting(true);

    try {
      await authApi.requestLoginOtp({ email: trimmedEmail });
      setOtpSent(true);
      setResendTimer(30);
      setInfoMsg('If an account exists for this email, a 6-digit login code has been sent.');
    } catch (err: any) {
      setError(getErrorMessage(err, 'Unable to send login code.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleOtpLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitLockRef.current) return;
    setError(null);

    if (!/^[0-9]{6}$/.test(otp.trim())) {
      setError('Please enter a valid 6-digit code.');
      return;
    }

    submitLockRef.current = true;
    setIsSubmitting(true);

    try {
      const res = await authApi.loginWithOtp({ email: email.trim(), otp: otp.trim() });
      if (res.data?.success && res.data.data?.accessToken) {
        setSession(res.data.data);
        analytics.trackLogin('otp');
        navigate(redirectTarget, { replace: true });
      } else {
        setError('Unable to sign in. Please try again.');
      }
    } catch (err: any) {
      setError(getErrorMessage(err, 'Invalid or expired verification code.'));
    } finally {
      submitLockRef.current = false;
      setIsSubmitting(false);
    }
  };

  const handleResendCode = async (purpose: 'LOGIN' | 'REGISTRATION_VERIFICATION') => {
    if (resendTimer > 0 || submitLockRef.current) return;
    setError(null);
    setInfoMsg(null);
    submitLockRef.current = true;
    try {
      if (isFirebaseEnabled && purpose === 'REGISTRATION_VERIFICATION') {
        await firebaseResendVerificationEmail();
        setResendTimer(30);
        setInfoMsg('Verification link resent! Please check your inbox and Spam folder.');
        return;
      }
      await authApi.resendOtp({ email: email.trim(), purpose });
      setResendTimer(30);
      setInfoMsg('If an account exists for this email, a new verification code has been sent.');
    } catch (err: any) {
      setError(isFirebaseEnabled ? getFirebaseErrorMessage(err) : getErrorMessage(err, 'Unable to resend code right now.'));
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
          {loginMode === 'verify-email' ? 'Verify your email' : 'Sign in to your account'}
        </h2>
        <p className="mt-1 text-sm text-slate-600">
          Or{' '}
          <Link to="/register" className="font-semibold text-brand-600 hover:text-brand-700">
            create a free account
          </Link>
        </p>
      </div>

      <div className="mt-8 sm:mx-auto sm:w-full sm:max-w-md">
        <div className="bg-white py-8 px-4 shadow-sm border border-slate-200 sm:rounded-xl sm:px-10">
          {loginMode !== 'verify-email' && !isFirebaseEnabled && (
            <div className="flex border-b border-slate-200 mb-6">
              <button
                type="button"
                onClick={() => switchMode('password')}
                className={`flex-1 py-2 text-xs font-semibold border-b-2 text-center transition-colors ${
                  loginMode === 'password' ? 'border-brand-600 text-brand-600' : 'border-transparent text-slate-500 hover:text-slate-700'
                }`}
              >
                Password Login
              </button>
              <button
                type="button"
                onClick={() => switchMode('otp')}
                className={`flex-1 py-2 text-xs font-semibold border-b-2 text-center transition-colors ${
                  loginMode === 'otp' ? 'border-brand-600 text-brand-600' : 'border-transparent text-slate-500 hover:text-slate-700'
                }`}
              >
                Login with OTP
              </button>
            </div>
          )}

          {error && (
            <div role="alert" className="mb-4 p-3 bg-rose-50 border border-rose-200 rounded-lg text-rose-800 text-xs flex items-center gap-2">
              <AlertCircle className="w-4 h-4 shrink-0 text-rose-600" />
              <span>{error}</span>
            </div>
          )}

          {infoMsg && (
            <div role="status" className="mb-4 p-3 bg-indigo-50 border border-indigo-200 rounded-lg text-indigo-800 text-xs flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 shrink-0 text-indigo-600" />
              <span>{infoMsg}</span>
            </div>
          )}

          {loginMode === 'password' ? (
            <form className="space-y-4" onSubmit={handlePasswordLogin} noValidate>
              <div>
                <label htmlFor="login-email" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                  Email Address
                </label>
                <input
                  id="login-email"
                  type="email"
                  required
                  autoComplete="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-sm focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                />
              </div>

              <div>
                <div className="flex items-center justify-between mb-1">
                  <label htmlFor="login-password" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                    Password
                  </label>
                  <Link to="/forgot-password" className="text-xs font-medium text-brand-600 hover:underline">
                    Forgot password?
                  </Link>
                </div>
                <div className="relative">
                  <input
                    id="login-password"
                    type={showPassword ? 'text' : 'password'}
                    required
                    autoComplete="current-password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="••••••••"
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
              </div>

              <button
                type="submit"
                disabled={isSubmitting}
                className="w-full py-2.5 px-4 bg-brand-600 hover:bg-brand-700 disabled:opacity-60 text-white font-semibold text-sm rounded-lg shadow-sm transition-colors flex items-center justify-center gap-2"
              >
                {isSubmitting ? (
                  <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin"></div>
                ) : (
                  <>
                    Sign In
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
                    onClick={handleGoogleSignIn}
                    className="w-full py-2.5 px-4 bg-white hover:bg-slate-50 border border-slate-300 text-slate-800 font-semibold text-sm rounded-lg shadow-2xs transition-colors flex items-center justify-center gap-2 disabled:opacity-60"
                  >
                    <svg className="w-4 h-4" viewBox="0 0 24 24" aria-hidden="true">
                      <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"/>
                      <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"/>
                      <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"/>
                      <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"/>
                    </svg>
                    Continue with Google
                  </button>
                </>
              )}
            </form>
          ) : loginMode === 'verify-email' && isFirebaseEnabled ? (
            <div className="space-y-4">
              <p className="text-xs text-slate-600 text-center">
                We sent a verification link to <strong className="text-slate-900">{email}</strong>. Click the link in your inbox (or Spam folder), then click below.
              </p>
              <button
                type="button"
                disabled={isSubmitting}
                onClick={handleCheckFirebaseVerified}
                className="w-full py-2.5 px-4 bg-emerald-600 hover:bg-emerald-700 disabled:opacity-60 text-white font-semibold text-sm rounded-lg shadow-sm transition-colors flex items-center justify-center gap-2"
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
              <div className="flex items-center justify-between pt-2 text-xs">
                <button
                  type="button"
                  onClick={() => switchMode('password')}
                  className="text-slate-600 hover:text-slate-900 font-medium"
                >
                  ← Back to Sign In
                </button>
                <button
                  type="button"
                  disabled={resendTimer > 0}
                  onClick={() => handleResendCode('REGISTRATION_VERIFICATION')}
                  className="inline-flex items-center gap-1 font-semibold text-brand-600 hover:text-brand-700 disabled:text-slate-400"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  {resendTimer > 0 ? `Resend in ${resendTimer}s` : 'Resend Link'}
                </button>
              </div>
            </div>
          ) : loginMode === 'verify-email' ? (
            <form className="space-y-4" onSubmit={handleVerifyPendingEmail} noValidate>
              <p className="text-xs text-slate-600 text-center">
                Enter the 6-digit code sent to <strong className="text-slate-900">{email}</strong>
              </p>
              <div>
                <label htmlFor="verify-email-otp" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1 text-center">
                  6-Digit Verification Code
                </label>
                <input
                  id="verify-email-otp"
                  type="text"
                  inputMode="numeric"
                  required
                  maxLength={6}
                  autoComplete="one-time-code"
                  value={otp}
                  onChange={(e) => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                  placeholder="123456"
                  className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-center font-mono text-base font-bold tracking-widest focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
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
                    Verify & Sign In
                    <CheckCircle2 className="w-4 h-4" />
                  </>
                )}
              </button>
              <div className="flex items-center justify-between pt-2 text-xs">
                <button
                  type="button"
                  onClick={() => switchMode('password')}
                  className="text-slate-600 hover:text-slate-900 font-medium"
                >
                  ← Back to Sign In
                </button>
                <button
                  type="button"
                  disabled={resendTimer > 0}
                  onClick={() => handleResendCode('REGISTRATION_VERIFICATION')}
                  className="inline-flex items-center gap-1 font-semibold text-brand-600 hover:text-brand-700 disabled:text-slate-400"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  {resendTimer > 0 ? `Resend in ${resendTimer}s` : 'Resend Code'}
                </button>
              </div>
            </form>
          ) : (
            <form className="space-y-4" onSubmit={!otpSent ? handleRequestLoginOtp : handleOtpLogin} noValidate>
              <div>
                <label htmlFor="otp-email" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                  Registered Email Address
                </label>
                <input
                  id="otp-email"
                  type="email"
                  required
                  autoComplete="email"
                  disabled={otpSent}
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-sm focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 disabled:opacity-70"
                />
              </div>

              {otpSent && (
                <div>
                  <label htmlFor="login-otp-code" className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-1">
                    Enter 6-Digit OTP Code
                  </label>
                  <input
                    id="login-otp-code"
                    type="text"
                    inputMode="numeric"
                    required
                    maxLength={6}
                    autoComplete="one-time-code"
                    value={otp}
                    onChange={(e) => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                    placeholder="123456"
                    className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-lg text-center font-mono text-base font-bold tracking-widest focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                  />
                </div>
              )}

              <button
                type="submit"
                disabled={isSubmitting || (otpSent && otp.length !== 6)}
                className="w-full py-2.5 px-4 bg-brand-600 hover:bg-brand-700 disabled:opacity-60 text-white font-semibold text-sm rounded-lg shadow-sm transition-colors flex items-center justify-center gap-2"
              >
                {isSubmitting ? (
                  <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin"></div>
                ) : !otpSent ? (
                  <>
                    Send Login OTP
                    <Mail className="w-4 h-4" />
                  </>
                ) : (
                  <>
                    Verify OTP & Sign In
                    <KeyRound className="w-4 h-4" />
                  </>
                )}
              </button>

              {otpSent && (
                <div className="flex items-center justify-between pt-2 text-xs">
                  <button
                    type="button"
                    onClick={() => { setOtpSent(false); setOtp(''); setError(null); setInfoMsg(null); }}
                    className="text-slate-600 hover:text-slate-900 font-medium"
                  >
                    Change email
                  </button>
                  <button
                    type="button"
                    disabled={resendTimer > 0}
                    onClick={() => handleResendCode('LOGIN')}
                    className="inline-flex items-center gap-1 font-semibold text-brand-600 hover:text-brand-700 disabled:text-slate-400"
                  >
                    <RefreshCw className="w-3.5 h-3.5" />
                    {resendTimer > 0 ? `Resend in ${resendTimer}s` : 'Resend OTP'}
                  </button>
                </div>
              )}
            </form>
          )}
        </div>
      </div>
    </div>
  );
};
