import React, { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Box, CircularProgress, Typography } from '@mui/material';
 
const OtpVerifyPage = () => {
  const navigate = useNavigate();
 
  useEffect(() => {
    // Keycloak handles OTP/MFA.
    // This page should not handle OTP anymore.
    navigate('/login', { replace: true });
  }, [navigate]);
 
  return (
    <Box
      sx={{
        minHeight: '100vh',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 2,
        background: 'linear-gradient(160deg, #F4F5F9 0%, #EEF0FF 100%)',
      }}
    >
      <CircularProgress
        size={32}
        sx={{ color: '#27235C' }}
      />
 
      <Typography
        sx={{
          fontSize: '0.9rem',
          fontWeight: 600,
          color: '#27235C',
        }}
      >
        Redirecting to secure login...
      </Typography>
    </Box>
  );
};
 
export default OtpVerifyPage;
 