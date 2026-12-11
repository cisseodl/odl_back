package com.odc.aws_learning.auth.service.impl;

import com.odc.aws_learning.app.constante.UploadLink;
import com.odc.aws_learning.app.entity.Apprenant;
import com.odc.aws_learning.app.entity.Cohorte;
import com.odc.aws_learning.app.repository.ApprenantRepository;
import com.odc.aws_learning.app.repository.CohorteRepository;
import com.odc.aws_learning.app.service.AuditService;
import com.odc.aws_learning.app.service.SendEmailService;
import com.odc.aws_learning.app.service.UploadFileService;
import com.odc.aws_learning.auth.dao.request.SignUpRequest;
import com.odc.aws_learning.auth.dao.request.SigninRequest;
import com.odc.aws_learning.auth.dao.request.UpdatePass;
import com.odc.aws_learning.auth.dao.response.JwtAuthenticationResponse;
import com.odc.aws_learning.auth.entities.Role;
import com.odc.aws_learning.auth.entities.User;
import com.odc.aws_learning.auth.repository.UserRepository;
import com.odc.aws_learning.auth.service.AuthenticationService;
import com.odc.aws_learning.auth.service.JwtService;
import com.odc.aws_learning.auth.base.response.CResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthenticationServiceImpl implements AuthenticationService {
    private final UserRepository userRepository;
    private final ApprenantRepository apprenantRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final UploadFileService uploadFileService;
    private final SendEmailService sendEmailService;
    private final AuditService auditService;


    @Override
    public CResponse<JwtAuthenticationResponse> signup(SignUpRequest request, MultipartFile avatar) {
       try {
           // Check if user with this email already exists
           if (userRepository.findByEmail(request.getEmail()).isPresent()) {
               return CResponse.error("Cette adresse email est déjà utilisée pour un autre compte");
           }

           // save new user
           User user = new User();
           // Vérifier que les données essentielles sont présentes
           if (request.getFullName() == null || request.getFullName().trim().isEmpty()) {
               return CResponse.error("Le nom complet est requis.");
           }
           if (request.getEmail() == null || request.getEmail().trim().isEmpty()) {
               return CResponse.error("L'email est requis.");
           }
           // Le mot de passe est maintenant optionnel (pour permettre la création par admin sans mot de passe)
           // Si un mot de passe est fourni, on l'encode et on le sauvegarde
           // Sinon, on laisse le mot de passe null (il sera géré lors de la promotion en formateur/apprenant)
           
           user.setFullName(request.getFullName().trim());
           user.setEmail(request.getEmail().trim());
           // Phone est optionnel, donc on peut le laisser null si non fourni
           if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
               user.setPhone(request.getPhone().trim());
           }
           // user.setAdmin(true); // Removed as role is determined by linked entity
           user.setActivate(true); // User is active by default upon signup
           // Encoder le mot de passe seulement s'il est fourni
           if (request.getPassword() != null && !request.getPassword().trim().isEmpty()) {
               user.setPassword(passwordEncoder.encode(request.getPassword()));
           } else {
               // Laisser le mot de passe null - il sera géré lors de la promotion en formateur/apprenant
               user.setPassword(null);
           }
           if (avatar != null) {
               user.setAvatar(uploadFileService.uploadFile(avatar, UploadLink.DOWNLOAD_LINK + "/avatar"));
           }

           User savedUser = userRepository.save(user);
           userRepository.flush();

           // Ne pas créer le profil Apprenant si demande explicite (création par admin : le profil sera créé via "Créer profil apprenant" avec mdp par défaut et email)
           boolean skipApprenant = Boolean.TRUE.equals(request.getSkipApprenantProfile());
           if (!skipApprenant) {
               // Créer le profil Apprenant pour que l'inscrit ait le rôle APPRENANT et apparaisse dans la liste (admin + dash apprenant)
               Apprenant apprenant = new Apprenant(savedUser);
               apprenant.setEmail(savedUser.getEmail());
               apprenant.setActivate(true);
               if (savedUser.getFullName() != null && !savedUser.getFullName().trim().isEmpty()) {
                   String[] parts = savedUser.getFullName().trim().split("\\s+", 2);
                   apprenant.setPrenom(parts[0]);
                   apprenant.setNom(parts.length > 1 ? parts[1] : "");
               }
               Apprenant savedApprenant = apprenantRepository.save(apprenant);
               apprenantRepository.flush();
               savedUser.setApprenant(savedApprenant);
               userRepository.save(savedUser);
               userRepository.flush();
           }

           // Recharger avec rôles pour que le token contienne les rôles actuels (APPRENANT si profil créé, sinon USER)
           savedUser = userRepository.findByEmailWithRoles(savedUser.getEmail())
                   .orElseThrow(() -> new RuntimeException("Erreur lors de la sauvegarde de l'utilisateur"));

           System.out.println("User saved with ID: " + savedUser.getId());
           System.out.println("User fullName: " + savedUser.getFullName());
           System.out.println("User email: " + savedUser.getEmail());
           System.out.println("User phone: " + savedUser.getPhone());

           if (savedUser.getFullName() == null || savedUser.getFullName().trim().isEmpty()) {
               System.err.println("WARNING: User fullName is null or empty! User ID: " + savedUser.getId());
           }

           var jwt = jwtService.generateToken(savedUser);
           JwtAuthenticationResponse authenticationResponse = new JwtAuthenticationResponse(jwt, savedUser);

           Map<String, Object> signupDetails = new HashMap<>();
           signupDetails.put("targetUserId", savedUser.getId());
           signupDetails.put("email", savedUser.getEmail());
           signupDetails.put("skipApprenantProfile", skipApprenant);
           auditService.logActorAction(savedUser, "USER_SIGNUP", "user:" + savedUser.getId(), signupDetails, "SUCCESS");

           // Ne pas envoyer d'email lors de la création d'un utilisateur
           // L'email sera envoyé uniquement lors de la promotion à un rôle (admin, instructeur, apprenant)
           
           return CResponse.success(authenticationResponse, "Création de l'utilisateur réussie");
       } catch (Exception e) {
           System.err.println(e);
           e.printStackTrace(); // For debugging
           return CResponse.error("Erreur de création de compte");
       }
    }



    @Override
    public CResponse<?> updatePassword(UpdatePass updatePass) {
        try {
            Optional<User> applicationUser = userRepository.findByEmail(updatePass.getUsername());
            if (applicationUser.isPresent()) {
                Authentication authentication = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(updatePass.getUsername(), updatePass.getPass1()));
                System.out.println("auth value: " + authentication);

                applicationUser.get().setPassword(passwordEncoder.encode(updatePass.getPass2()));
                userRepository.save(applicationUser.get());
                Map<String, Object> pwdDetails = new HashMap<>();
                pwdDetails.put("email", applicationUser.get().getEmail());
                auditService.logActorAction(applicationUser.get(), "PASSWORD_CHANGED", "user:" + applicationUser.get().getId(), pwdDetails, "SUCCESS");
                return CResponse.success(null, "Mot de passe modifié avec succès.");
            }
            return CResponse.error("Cet utilisateur n'existe pas");
        } catch (Exception e) {
            System.err.println(e);
            Map<String, Object> failDetails = new HashMap<>();
            failDetails.put("email", updatePass != null ? updatePass.getUsername() : null);
            auditService.logAnonymousAction("PASSWORD_CHANGED", "auth", failDetails, "FAILURE");
            return CResponse.error("Modification du mot de passe échoué. Merci de vérifier si l'ancien mot de passe est correct");
        }
    }

    @Override
    public CResponse<JwtAuthenticationResponse> signin(SigninRequest request) {
        try {
            // Charger l'utilisateur avec admin/instructor/apprenant pour getAuthorities() et sérialisation JSON
            Optional<User> userOptional = userRepository.findByEmailWithRoles(request.getEmail());
            if (userOptional.isEmpty()) {
                System.err.println("DEBUG - Tentative de connexion avec email inexistant: " + request.getEmail());
                Map<String, Object> failDetails = new HashMap<>();
                failDetails.put("email", request.getEmail());
                failDetails.put("reason", "USER_NOT_FOUND");
                auditService.logAnonymousAction("LOGIN_FAILED", "auth", failDetails, "FAILURE");
                return CResponse.error("Email ou mot de passe incorrect.");
            }
            
            User user = userOptional.get();
            System.out.println("DEBUG - Tentative de connexion pour: " + request.getEmail() + " | Activate: " + user.getActivate());
            
            // Authentifier l'utilisateur avec Spring Security
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword()));
            
            // Générer le token JWT
            var jwt = jwtService.generateToken(user);
            JwtAuthenticationResponse authenticationResponse = new JwtAuthenticationResponse(jwt, user);
            
            Map<String, Object> loginDetails = new HashMap<>();
            loginDetails.put("email", user.getEmail());
            auditService.logActorAction(user, "LOGIN_SUCCESS", "auth", loginDetails, "SUCCESS");

            System.out.println("DEBUG - Connexion réussie pour: " + request.getEmail());
            return CResponse.success(authenticationResponse, "Authentification réussie");
            
        } catch (BadCredentialsException e) {
            System.err.println("DEBUG - BadCredentialsException pour: " + request.getEmail() + " | Message: " + e.getMessage());
            Optional<User> existing = userRepository.findByEmail(request.getEmail());
            Map<String, Object> failDetails = new HashMap<>();
            failDetails.put("email", request.getEmail());
            failDetails.put("reason", "BAD_CREDENTIALS");
            if (existing.isPresent()) {
                auditService.logActorAction(existing.get(), "LOGIN_FAILED", "auth", failDetails, "FAILURE");
            } else {
                auditService.logAnonymousAction("LOGIN_FAILED", "auth", failDetails, "FAILURE");
            }
            return CResponse.error("Email ou mot de passe incorrect.");
        } catch (AuthenticationException e) {
            System.err.println("DEBUG - AuthenticationException pour: " + request.getEmail() + " | Type: " + e.getClass().getSimpleName() + " | Message: " + e.getMessage());
            Optional<User> existing = userRepository.findByEmail(request.getEmail());
            Map<String, Object> failDetails = new HashMap<>();
            failDetails.put("email", request.getEmail());
            failDetails.put("reason", e.getClass().getSimpleName());
            if (existing.isPresent()) {
                auditService.logActorAction(existing.get(), "LOGIN_FAILED", "auth", failDetails, "FAILURE");
            } else {
                auditService.logAnonymousAction("LOGIN_FAILED", "auth", failDetails, "FAILURE");
            }
            return CResponse.error("Erreur d'authentification. Veuillez vérifier vos identifiants.");
        } catch (Exception e) {
            System.err.println("DEBUG - Exception inattendue lors de la connexion: " + e.getClass().getSimpleName());
            e.printStackTrace();
            return CResponse.error("Une erreur s'est produite lors de la connexion. Veuillez réessayer.");
        }
    }

    String makePassword(int qoutas) {
        String passArray = "qwertyuiopasdfgghjklzxcvbnmQWERTYUIOPASDFGHJKLZXCVBNM!@#$%^&*0123456789";
        int charactersLength = passArray.length();
        String result = "";
        for (int i = 0; i < qoutas; i++) {
            result += passArray.charAt((int) Math.floor(Math.random() * charactersLength));
        }
        return result;
    }

    public CResponse<?> forgetPass(String username) {
        try {
            Optional<User> applicationUser = userRepository.findByEmail(username);
            if (applicationUser.isPresent()) {
                String newPass = makePassword(6);
                applicationUser.get().setPassword(passwordEncoder.encode(newPass));
                userRepository.save(applicationUser.get());
                Map<String, Object> resetDetails = new HashMap<>();
                resetDetails.put("email", applicationUser.get().getEmail());
                auditService.logActorAction(applicationUser.get(), "PASSWORD_RESET", "user:" + applicationUser.get().getId(), resetDetails, "SUCCESS");
                // Email désactivé pour le développement local
                // sendEmailService.sendEmailWithAttachment(applicationUser.get().getEmail(), newPass, "LOGIS NOUVEAU MOT DE PASSE");
                System.out.println("DEBUG - Nouveau mot de passe généré: " + newPass);
                return CResponse.success(applicationUser.get().getEmail(), "Nouveau mot de passe généré (vérifiez les logs pour le mot de passe).");
            }
            return CResponse.error("Cet utilisateur n'existe pas.");

        } catch (Exception e) {
            return CResponse.error("Erreur de rénitialisation de mot de passe.");
        }
    }
}
