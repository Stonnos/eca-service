package com.ecaservice.oauth.service;

import com.ecaservice.common.web.exception.EntityNotFoundException;
import com.ecaservice.oauth.AbstractJpaTest;
import com.ecaservice.oauth.config.AppProperties;
import com.ecaservice.oauth.dto.ChangeEmailRequest;
import com.ecaservice.oauth.entity.ChangeEmailRequestEntity;
import com.ecaservice.oauth.entity.UserEntity;
import com.ecaservice.oauth.exception.ChangeEmailRequestAlreadyExistsException;
import com.ecaservice.oauth.exception.EmailAlreadyBoundException;
import com.ecaservice.oauth.exception.InvalidPasswordException;
import com.ecaservice.oauth.exception.InvalidTokenException;
import com.ecaservice.oauth.repository.ChangeEmailRequestRepository;
import com.ecaservice.oauth.repository.UserEntityRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.UUID;

import static com.ecaservice.oauth.TestHelperUtils.createUserEntity;
import static org.apache.commons.codec.digest.DigestUtils.md5Hex;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for checking {@link ChangeEmailService} functionality.
 *
 * @author Roman Batygin
 */
@Import(AppProperties.class)
class ChangeEmailServiceTest extends AbstractJpaTest {

    private static final String PASSWORD = "pa66word!";
    private static final String NEW_EMAIL = "newemail@mail.ru";
    private static final String OLD_EMAIL = "oldemail@mail.ru";
    private static final String INVALID_USERNAME = "abc";
    private static final String CONFIRMATION_CODE = "code";
    private static final String INVALID_PASSWORD = "invalidPassword";

    @MockitoBean
    private Oauth2RevokeTokenService oauth2RevokeTokenService;

    @Autowired
    private AppProperties appProperties;
    @Autowired
    private UserEntityRepository userEntityRepository;
    @Autowired
    private ChangeEmailRequestRepository changeEmailRequestRepository;

    private ChangeEmailService changeEmailService;

    private PasswordEncoder passwordEncoder;

    private UserEntity userEntity;

    @Override
    public void init() {
        passwordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        changeEmailService = new ChangeEmailService(appProperties, oauth2RevokeTokenService, passwordEncoder,
                changeEmailRequestRepository, userEntityRepository);
        userEntity = createAndSaveUser();
    }

    @Override
    public void deleteAll() {
        changeEmailRequestRepository.deleteAll();
        userEntityRepository.deleteAll();
    }

    @Test
    void testCreateChangeEmailRequest() {
        internalTestCreateChangeEmailRequest(NEW_EMAIL);
        assertThat(changeEmailRequestRepository.count()).isOne();
    }

    @Test
    void testCreateChangeEmailRequestWithSameEmailValue() {
        assertThrows(EmailAlreadyBoundException.class,
                () -> internalTestCreateChangeEmailRequest(userEntity.getEmail()));
        assertThat(changeEmailRequestRepository.count()).isZero();
    }

    @Test
    void testCreateChangeEmailRequestWithPreviousExpired() {
        createAndSaveChangeEmailRequestEntity(
                LocalDateTime.now().minusMinutes(appProperties.getChangeEmail().getValidityMinutes()), null);
        internalTestCreateChangeEmailRequest(NEW_EMAIL);
        assertThat(changeEmailRequestRepository.count()).isEqualTo(2L);
    }

    @Test
    void testCreateChangeEmailRequestWithPreviousConfirmed() {
        createAndSaveChangeEmailRequestEntity(
                LocalDateTime.now().plusMinutes(appProperties.getChangeEmail().getValidityMinutes()),
                LocalDateTime.now().minusMinutes(1L));
        internalTestCreateChangeEmailRequest(NEW_EMAIL);
        assertThat(changeEmailRequestRepository.count()).isEqualTo(2L);
    }

    @Test
    void testCreateChangeEmailRequestWithChangeEmailRequestAlreadyExistsException() {
        var changeEmailRequest = new ChangeEmailRequest(NEW_EMAIL, PASSWORD);
        var actual = changeEmailService.createChangeEmailRequest(userEntity.getLogin(), changeEmailRequest);
        assertThat(actual).isNotNull();
        String username = userEntity.getLogin();
        assertThrows(ChangeEmailRequestAlreadyExistsException.class,
                () -> changeEmailService.createChangeEmailRequest(username, changeEmailRequest));
        assertThat(changeEmailRequestRepository.count()).isOne();
    }

    @Test
    void testCreateChangeEmailRequestWithInvalidPassword() {
        var changeEmailRequest = new ChangeEmailRequest(NEW_EMAIL, INVALID_PASSWORD);
        assertThrows(InvalidPasswordException.class,
                () -> changeEmailService.createChangeEmailRequest(userEntity.getLogin(), changeEmailRequest));
    }

    @Test
    void testCreateChangeEmailRequestForNotExistingUser() {
        var changeEmailRequest = new ChangeEmailRequest(NEW_EMAIL, PASSWORD);
        assertThrows(EntityNotFoundException.class,
                () -> changeEmailService.createChangeEmailRequest(INVALID_USERNAME, changeEmailRequest));
    }

    @Test
    void testChangeEmailForNotExistingToken() {
        assertThrows(InvalidTokenException.class,
                () -> changeEmailService.confirmChangeEmail(UUID.randomUUID().toString(), CONFIRMATION_CODE));
    }

    @Test
    void testChangeEmailForAlreadyConfirmedRequest() {
        var changeEmailRequestEntity = createAndSaveChangeEmailRequestEntity(
                LocalDateTime.now().plusMinutes(appProperties.getChangeEmail().getValidityMinutes()),
                LocalDateTime.now().minusMinutes(1L));
        assertThrows(InvalidTokenException.class,
                () -> changeEmailService.confirmChangeEmail(changeEmailRequestEntity.getToken(), CONFIRMATION_CODE));
    }

    @Test
    void testChangeEmailForExpiredToken() {
        var changeEmailRequestEntity =
                createAndSaveChangeEmailRequestEntity(LocalDateTime.now().minusDays(1L), null);
        assertThrows(InvalidTokenException.class,
                () -> changeEmailService.confirmChangeEmail(changeEmailRequestEntity.getToken(), CONFIRMATION_CODE));

    }

    @Test
    void testChangeEmailForRevokedRequest() {
        var changeEmailRequestEntity = createAndSaveChangeEmailRequestEntity(
                LocalDateTime.now().plusMinutes(appProperties.getChangeEmail().getValidityMinutes()), null);
        changeEmailRequestEntity.setRevocationDate(LocalDateTime.now());
        changeEmailRequestRepository.save(changeEmailRequestEntity);
        assertThrows(InvalidTokenException.class,
                () -> changeEmailService.confirmChangeEmail(changeEmailRequestEntity.getToken(), CONFIRMATION_CODE));
    }

    @Test
    void testChangeEmail() {
        var changeEmailRequestEntity = createAndSaveChangeEmailRequestEntity(
                LocalDateTime.now().plusMinutes(appProperties.getChangeEmail().getValidityMinutes()), null);
        changeEmailService.confirmChangeEmail(changeEmailRequestEntity.getToken(), CONFIRMATION_CODE);
        ChangeEmailRequestEntity actual =
                changeEmailRequestRepository.findById(changeEmailRequestEntity.getId()).orElse(null);
        assertThat(actual).isNotNull();
        assertThat(actual.getConfirmationDate()).isNotNull();
        assertThat(actual.getUserEntity().getEmail()).isEqualTo(changeEmailRequestEntity.getNewEmail());
    }

    @Test
    void testRevokeChangeEmailForExpiredToken() {
        var changeEmailRequestEntity =
                createAndSaveChangeEmailRequestEntity(LocalDateTime.now().plusHours(1L), null);
        String revocationToken = UUID.randomUUID().toString();
        changeEmailRequestEntity.setRevocationToken(md5Hex(revocationToken));
        changeEmailRequestEntity.setRevocationExpireAt(LocalDateTime.now().minusMinutes(1L));
        changeEmailRequestRepository.save(changeEmailRequestEntity);
        assertThrows(InvalidTokenException.class, () -> changeEmailService.revokeChangeEmailRequest(revocationToken));
    }

    @Test
    void testRevokeChangeEmailForAlreadyRevoked() {
        var changeEmailRequestEntity =
                createAndSaveChangeEmailRequestEntity(LocalDateTime.now().plusHours(1L), null);
        String revocationToken = UUID.randomUUID().toString();
        changeEmailRequestEntity.setRevocationToken(md5Hex(revocationToken));
        changeEmailRequestEntity.setRevocationDate(LocalDateTime.now());
        changeEmailRequestRepository.save(changeEmailRequestEntity);
        assertThrows(InvalidTokenException.class, () -> changeEmailService.revokeChangeEmailRequest(revocationToken));
    }

    @Test
    void testRevokeChangeEmailWithInvalidToken() {
        var changeEmailRequestEntity =
                createAndSaveChangeEmailRequestEntity(LocalDateTime.now().plusHours(1L), null);
        changeEmailRequestRepository.save(changeEmailRequestEntity);
        assertThrows(InvalidTokenException.class,
                () -> changeEmailService.revokeChangeEmailRequest(UUID.randomUUID().toString()));
    }

    @Test
    void testRevokeChangeEmailRequest() {
        var changeEmailRequestEntity =
                createAndSaveChangeEmailRequestEntity(LocalDateTime.now().plusHours(1L), null);
        String revocationToken = UUID.randomUUID().toString();
        changeEmailRequestEntity.setRevocationToken(md5Hex(revocationToken));
        changeEmailRequestRepository.save(changeEmailRequestEntity);
        changeEmailService.revokeChangeEmailRequest(revocationToken);
        var expectedRequest = changeEmailRequestRepository.findById(changeEmailRequestEntity.getId()).orElse(null);
        assertThat(expectedRequest).isNotNull();
        assertThat(expectedRequest.getRevocationDate()).isNotNull();
        assertThat(expectedRequest.getUserEntity().getEmail()).isEqualTo(OLD_EMAIL);
    }

    @Test
    void testGetChangeEmailRequestStatusForEmptyRequests() {
        testInactiveChangeEmailRequestStatus();
    }

    @Test
    void testGetActiveChangeEmailRequest() {
        var changeEmailRequestEntity = createAndSaveChangeEmailRequestEntity(
                LocalDateTime.now().plusMinutes(appProperties.getChangeEmail().getValidityMinutes()), null);
        var changeEmailStatusDto = changeEmailService.getChangeEmailRequestStatus(userEntity.getLogin());
        assertThat(changeEmailStatusDto).isNotNull();
        assertThat(changeEmailStatusDto.isActive()).isTrue();
        assertThat(changeEmailStatusDto.getNewEmail()).isEqualTo(changeEmailRequestEntity.getNewEmail());
    }

    @Test
    void testGetChangeEmailRequestStatusForAlreadyConfirmedRequest() {
        createAndSaveChangeEmailRequestEntity(
                LocalDateTime.now().plusMinutes(appProperties.getChangeEmail().getValidityMinutes()),
                LocalDateTime.now().minusMinutes(1L));
        testInactiveChangeEmailRequestStatus();
    }

    @Test
    void testGetChangeEmailRequestStatusForExpiredToken() {
        createAndSaveChangeEmailRequestEntity(LocalDateTime.now().minusDays(1L), null);
        testInactiveChangeEmailRequestStatus();
    }

    @Test
    void testGetChangeEmailRequestStatusForRevokedRequest() {
        var request = createAndSaveChangeEmailRequestEntity(LocalDateTime.now().minusDays(1L), null);
        request.setRevocationDate(LocalDateTime.now());
        testInactiveChangeEmailRequestStatus();
    }

    private UserEntity createAndSaveUser() {
        UserEntity userEntity = createUserEntity();
        userEntity.setPassword(passwordEncoder.encode(PASSWORD));
        userEntity.setEmail(OLD_EMAIL);
        userEntity.setRoles(Collections.emptySet());
        return userEntityRepository.save(userEntity);
    }

    private void testInactiveChangeEmailRequestStatus() {
        var changeEmailStatusDto = changeEmailService.getChangeEmailRequestStatus(userEntity.getLogin());
        assertThat(changeEmailStatusDto).isNotNull();
        assertThat(changeEmailStatusDto.isActive()).isFalse();
    }

    private ChangeEmailRequestEntity createAndSaveChangeEmailRequestEntity(LocalDateTime expireDate,
                                                                           LocalDateTime confirmationDate) {
        ChangeEmailRequestEntity changeEmailRequestEntity = new ChangeEmailRequestEntity();
        changeEmailRequestEntity.setConfirmationCode(md5Hex(CONFIRMATION_CODE));
        changeEmailRequestEntity.setToken(UUID.randomUUID().toString());
        changeEmailRequestEntity.setRevocationToken(md5Hex(UUID.randomUUID().toString()));
        changeEmailRequestEntity.setExpireDate(expireDate);
        changeEmailRequestEntity.setConfirmationDate(confirmationDate);
        changeEmailRequestEntity.setUserEntity(userEntity);
        changeEmailRequestEntity.setNewEmail(NEW_EMAIL);
        changeEmailRequestEntity.setOldEmail(OLD_EMAIL);
        changeEmailRequestEntity.setRevocationExpireAt(LocalDateTime.now().plusHours(1));
        changeEmailRequestEntity.setCreated(LocalDateTime.now());
        return changeEmailRequestRepository.save(changeEmailRequestEntity);
    }

    private void internalTestCreateChangeEmailRequest(String email) {
        var changeEmailRequest = new ChangeEmailRequest(email, PASSWORD);
        var actual = changeEmailService.createChangeEmailRequest(userEntity.getLogin(), changeEmailRequest);
        assertThat(actual).isNotNull();
        assertThat(actual.getToken()).isNotNull();
        assertThat(actual.getLogin()).isNotNull();
        assertThat(actual.getEmail()).isNotNull();
        assertThat(actual.getTokenId()).isNotNull();
        var changeEmailRequestEntity = changeEmailRequestRepository.findById(actual.getTokenId())
                .orElse(null);
        assertThat(changeEmailRequestEntity).isNotNull();
        assertThat(changeEmailRequestEntity.getExpireDate()).isNotNull();
        assertThat(changeEmailRequestEntity.getUserEntity()).isNotNull();
        assertThat(changeEmailRequestEntity.getNewEmail()).isEqualTo(NEW_EMAIL);
    }
}
