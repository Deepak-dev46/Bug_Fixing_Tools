package com.serviceeverz.emailservice.service;

import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class EmailService {
	private final JavaMailSender mailSender;

	public EmailService(JavaMailSender mailSender) {
		this.mailSender = mailSender;
	}

	public void sendOtp(String to, String otp) {
	    try {
	        MimeMessage msg = mailSender.createMimeMessage();
	        MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");

	        helper.setTo(to);
	        helper.setSubject("ServiceEverZ OTP Verification");

	        helper.setText(
	                "<h3>Your OTP</h3><p>OTP: <b>" + otp + "</b></p>" +
	                "<p>Expires in 5 minutes</p>",
	                true
	        );

	        mailSender.send(msg);
	    } catch (Exception e) {
	        throw new RuntimeException(e);
	    }
	}
	
	public void sendTempPassword(String to, String tempPw, String empId) {
		try {
			MimeMessage msg = mailSender.createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
			helper.setTo(to);
			helper.setSubject("ServiceEverZ - Temporary Password");
			helper.setText("<html><body><h3>Welcome to ServiceEverZ</h3><p>Employee ID: " + empId
					+ "</p><p>Temporary Password: <b>" + tempPw
					+ "</b></p><p>Please change it on first login.</p></body></html>", true);
			mailSender.send(msg);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	public void sendWelcomeEmail(String to, String firstName, String lastName, String designationName) {
		try {
			MimeMessage msg = mailSender.createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(msg, true, "UTF-8");
			helper.setTo(to);
			helper.setSubject("Welcome to ServiceEverZ 360!");

			String fullName = ((firstName == null ? "" : firstName) + " "
					+ (lastName == null ? "" : lastName)).trim();
			String roleLine = (designationName == null || designationName.isBlank())
					? ""
					: "<p>Your designation: <b>" + designationName + "</b></p>";

			helper.setText(
					"<html><body>"
							+ "<h3>Welcome to ServiceEverZ 360, " + (fullName.isBlank() ? "there" : fullName) + "!</h3>"
							+ "<p>Your account has been created successfully.</p>"
							+ roleLine
							+ "<p>Check your inbox for a separate email with your temporary login password.</p>"
							+ "</body></html>",
					true
			);
			mailSender.send(msg);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}
}