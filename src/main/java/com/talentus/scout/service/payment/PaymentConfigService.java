package com.talentus.scout.service.payment;

import com.talentus.scout.config.MercadoPagoProperties;
import com.talentus.scout.config.VexPayProperties;
import com.talentus.scout.domain.entity.PaymentGatewaySetting;
import com.talentus.scout.domain.entity.SubscriptionPlan;
import com.talentus.scout.domain.entity.SubscriptionPlanCountry;
import com.talentus.scout.repository.PaymentGatewaySettingRepository;
import com.talentus.scout.repository.SubscriptionPlanCountryRepository;
import com.talentus.scout.repository.SubscriptionPlanRepository;
import com.talentus.scout.web.dto.BcvRateResponse;
import com.talentus.scout.web.dto.PaymentConfigResponse;
import com.talentus.scout.web.dto.PaymentGatewaySettingsDto;
import com.talentus.scout.web.dto.SubscriptionPlanDto;
import com.talentus.scout.web.dto.UpdatePaymentGatewaySettingsRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentConfigService {

    private final BcvRateService bcvRateService;
    private final SubscriptionPlanRepository subscriptionPlanRepository;
    private final SubscriptionPlanCountryRepository subscriptionPlanCountryRepository;
    private final PaymentGatewaySettingRepository paymentGatewaySettingRepository;
    private final VexPayProperties vexPayProperties;
    private final MercadoPagoProperties mercadoPagoProperties;
    private final IpGeolocationService ipGeolocationService;

    @Value("${talentus.payments.pago-movil.bank-name:Banco Nacional de Crédito (BNC)}")
    private String defaultBankName;

    @Value("${talentus.payments.pago-movil.phone-number:04141234567}")
    private String defaultPhoneNumber;

    @Value("${talentus.payments.pago-movil.id-number:J-50123456-7}")
    private String defaultIdNumber;

    @Value("${talentus.payments.pago-movil.account-holder:Talentus Scout C.A.}")
    private String defaultAccountHolder;

    @Value("${talentus.payments.binance.pay-id:283918273}")
    private String defaultBinancePayId;

    @Value("${talentus.payments.binance.wallet-address:TLsV5289FjK93kdJ8193jd93kd9}")
    private String defaultBinanceWalletAddress;

    @Value("${talentus.payments.binance.network:USDT (TRC-20 / BEP-20)}")
    private String defaultBinanceNetwork;

    @Value("${talentus.payments.binance.qr-image-url:/assets/images/binance-qr-sample.png}")
    private String defaultBinanceQrImageUrl;

    @Value("${talentus.payments.zelle.email:pagos@talentusscout.com}")
    private String defaultZelleEmail;

    @Value("${talentus.payments.zelle.account-holder:Talentus Scout LLC}")
    private String defaultZelleAccountHolder;

    @Value("${talentus.payments.zelle.qr-image-url:}")
    private String defaultZelleQrImageUrl;

    @Transactional(readOnly = true)
    public PaymentConfigResponse getPaymentConfig() {
        return getPaymentConfig("VE");
    }

    @Transactional(readOnly = true)
    public PaymentConfigResponse getPaymentConfig(String detectedCountryCode) {
        String country = (detectedCountryCode == null || detectedCountryCode.isBlank())
                ? IpGeolocationService.COUNTRY_GLOBAL
                : detectedCountryCode.trim().toUpperCase(Locale.ROOT);

        BcvRateResponse bcv = bcvRateService.getOfficialRate();
        BigDecimal fallbackClpRate = resolveFallbackClpRate();

        List<SubscriptionPlan> activePlans = subscriptionPlanRepository.findAllByIsActiveTrue();
        List<String> planIds = activePlans.stream().map(SubscriptionPlan::getId).toList();
        Map<String, List<SubscriptionPlanCountry>> configsByPlan = planIds.isEmpty()
                ? Map.of()
                : subscriptionPlanCountryRepository.findByPlanIdIn(planIds).stream()
                        .collect(Collectors.groupingBy(c -> c.getPlan().getId()));

        List<SubscriptionPlanDto> plans = new ArrayList<>();
        for (SubscriptionPlan plan : activePlans) {
            Optional<SubscriptionPlanCountry> matchedConfig = resolvePlanCountryConfig(
                    configsByPlan.getOrDefault(plan.getId(), List.of()),
                    country
            );
            if (matchedConfig.isPresent()) {
                plans.add(mapToDto(plan, matchedConfig.get(), country, fallbackClpRate));
            }
        }

        Optional<PaymentGatewaySetting> settingOpt = paymentGatewaySettingRepository.findSingleton();

        boolean rawPmEnabled = settingOpt.map(PaymentGatewaySetting::getPagoMovilEnabled).orElse(true);
        String pmCountries = settingOpt.map(PaymentGatewaySetting::getPagoMovilCountries).orElse("VE");
        boolean pmEnabled = rawPmEnabled && ipGeolocationService.isCountryAllowed(pmCountries, country);

        String bank = settingOpt.map(PaymentGatewaySetting::getPagoMovilBank).orElse(defaultBankName);
        String phone = settingOpt.map(PaymentGatewaySetting::getPagoMovilPhone).orElse(defaultPhoneNumber);
        String idNum = settingOpt.map(PaymentGatewaySetting::getPagoMovilIdNumber).orElse(defaultIdNumber);
        String holder = settingOpt.map(PaymentGatewaySetting::getPagoMovilAccountHolder).orElse(defaultAccountHolder);

        boolean rawBinanceEnabled = settingOpt.map(PaymentGatewaySetting::getBinanceManualEnabled).orElse(true);
        String binanceCountries = settingOpt.map(PaymentGatewaySetting::getBinanceCountries).orElse(IpGeolocationService.COUNTRY_ALL);
        boolean binanceEnabled = rawBinanceEnabled && ipGeolocationService.isCountryAllowed(binanceCountries, country);

        String payId = settingOpt.map(PaymentGatewaySetting::getBinancePayId).orElse(defaultBinancePayId);
        String wallet = settingOpt.map(PaymentGatewaySetting::getBinanceWalletAddress).orElse(defaultBinanceWalletAddress);
        String network = settingOpt.map(PaymentGatewaySetting::getBinanceNetwork).orElse(defaultBinanceNetwork);
        String qrUrl = settingOpt.map(PaymentGatewaySetting::getBinanceQrImageUrl).orElse(defaultBinanceQrImageUrl);

        boolean rawZelleEnabled = settingOpt.map(PaymentGatewaySetting::getZelleEnabled).orElse(true);
        String zelleCountries = settingOpt.map(PaymentGatewaySetting::getZelleCountries).orElse("VE");
        boolean zelleEnabled = rawZelleEnabled && ipGeolocationService.isCountryAllowed(zelleCountries, country);

        String zelleEmail = settingOpt.map(PaymentGatewaySetting::getZelleEmail).orElse(defaultZelleEmail);
        String zelleHolder = settingOpt.map(PaymentGatewaySetting::getZelleAccountHolder).orElse(defaultZelleAccountHolder);
        String zelleQrUrl = settingOpt.map(PaymentGatewaySetting::getZelleQrImageUrl).orElse(defaultZelleQrImageUrl);

        boolean rawVexpayEnabled = settingOpt.map(s -> s.getVexpayEnabled() != null ? s.getVexpayEnabled() : true).orElse(true);
        String vexpayCountries = settingOpt.map(PaymentGatewaySetting::getVexpayCountries).orElse("VE");
        boolean vexpayEnabled = rawVexpayEnabled && ipGeolocationService.isCountryAllowed(vexpayCountries, country);
        boolean vexpayConfigured = vexPayProperties.isConfigured();

        boolean rawMpEnabled = settingOpt.map(s -> s.getMercadoPagoEnabled() != null ? s.getMercadoPagoEnabled() : true).orElse(true);
        String mpCountries = settingOpt.map(PaymentGatewaySetting::getMercadoPagoCountries).orElse("CL");
        boolean mpEnabled = rawMpEnabled && ipGeolocationService.isCountryAllowed(mpCountries, country);
        boolean mpConfigured = mercadoPagoProperties.isConfigured();

        return PaymentConfigResponse.builder()
                .bcvRate(bcv.getRate())
                .bcvLastUpdated(bcv.getLastUpdated())
                .pagoMovilEnabled(pmEnabled)
                .bankName(bank)
                .phoneNumber(phone)
                .idNumber(idNum)
                .accountHolder(holder)
                .plans(plans)
                .binanceManualEnabled(binanceEnabled)
                .binancePayId(payId)
                .binanceWalletAddress(wallet)
                .binanceNetwork(network)
                .binanceQrImageUrl(qrUrl)
                .zelleEnabled(zelleEnabled)
                .zelleEmail(zelleEmail)
                .zelleAccountHolder(zelleHolder)
                .zelleQrImageUrl(zelleQrUrl != null && !zelleQrUrl.isBlank() ? zelleQrUrl : null)
                .vexpayEnabled(vexpayEnabled)
                .vexpayConfigured(vexpayConfigured)
                .detectedCountryCode(country)
                .detectedCountryName(ipGeolocationService.getCountryDisplayName(country))
                .mercadoPagoEnabled(mpEnabled)
                .mercadoPagoConfigured(mpConfigured)
                .clpFallbackRate(fallbackClpRate)
                .build();
    }

    @Transactional(readOnly = true)
    public PaymentGatewaySettingsDto getGatewaySettings() {
        PaymentGatewaySetting setting = paymentGatewaySettingRepository.findSingleton()
                .orElseGet(this::createDefaultSetting);
        return mapToGatewayDto(setting);
    }

    @Transactional
    public PaymentGatewaySettingsDto updateGatewaySettings(UpdatePaymentGatewaySettingsRequest request) {
        PaymentGatewaySetting setting = paymentGatewaySettingRepository.findSingleton()
                .orElseGet(this::createDefaultSetting);

        setting.setPagoMovilEnabled(request.getPagoMovilEnabled());
        setting.setPagoMovilBank(request.getPagoMovilBank().trim());
        setting.setPagoMovilPhone(request.getPagoMovilPhone().trim());
        setting.setPagoMovilIdNumber(request.getPagoMovilIdNumber().trim());
        setting.setPagoMovilAccountHolder(request.getPagoMovilAccountHolder().trim());

        setting.setBinanceManualEnabled(request.getBinanceManualEnabled());
        if (request.getBinancePayId() != null) {
            setting.setBinancePayId(request.getBinancePayId().trim());
        }
        if (request.getBinanceWalletAddress() != null) {
            setting.setBinanceWalletAddress(request.getBinanceWalletAddress().trim());
        }
        if (request.getBinanceNetwork() != null) {
            setting.setBinanceNetwork(request.getBinanceNetwork().trim());
        }

        if (request.getZelleEnabled() != null) {
            setting.setZelleEnabled(request.getZelleEnabled());
        }
        if (request.getZelleEmail() != null) {
            setting.setZelleEmail(request.getZelleEmail().trim());
        }
        if (request.getZelleAccountHolder() != null) {
            setting.setZelleAccountHolder(request.getZelleAccountHolder().trim());
        }
        if (request.getVexpayEnabled() != null) {
            setting.setVexpayEnabled(request.getVexpayEnabled());
        }
        if (request.getMercadoPagoEnabled() != null) {
            setting.setMercadoPagoEnabled(request.getMercadoPagoEnabled());
        }

        if (request.getPagoMovilCountries() != null) {
            setting.setPagoMovilCountries(ipGeolocationService.normalizeAndValidateCountryList(request.getPagoMovilCountries(), "Pago Móvil"));
        }
        if (request.getVexpayCountries() != null) {
            setting.setVexpayCountries(ipGeolocationService.normalizeAndValidateCountryList(request.getVexpayCountries(), "VexPay"));
        }
        if (request.getZelleCountries() != null) {
            setting.setZelleCountries(ipGeolocationService.normalizeAndValidateCountryList(request.getZelleCountries(), "Zelle"));
        }
        if (request.getBinanceCountries() != null) {
            setting.setBinanceCountries(ipGeolocationService.normalizeAndValidateCountryList(request.getBinanceCountries(), "Binance / USDT"));
        }
        if (request.getMercadoPagoCountries() != null) {
            setting.setMercadoPagoCountries(ipGeolocationService.normalizeAndValidateCountryList(request.getMercadoPagoCountries(), "Mercado Pago"));
        }

        PaymentGatewaySetting saved = paymentGatewaySettingRepository.save(setting);
        log.info("Payment gateway settings updated successfully by administrator: ID={}", saved.getId());
        return mapToGatewayDto(saved);
    }

    @Transactional
    public PaymentGatewaySettingsDto updateBinanceQrUrl(String qrImageUrl) {
        PaymentGatewaySetting setting = paymentGatewaySettingRepository.findSingleton()
                .orElseGet(this::createDefaultSetting);
        setting.setBinanceQrImageUrl(qrImageUrl);
        PaymentGatewaySetting saved = paymentGatewaySettingRepository.save(setting);
        log.info("Binance QR image URL updated successfully: {}", qrImageUrl);
        return mapToGatewayDto(saved);
    }

    @Transactional
    public PaymentGatewaySettingsDto updateZelleQrUrl(String qrImageUrl) {
        PaymentGatewaySetting setting = paymentGatewaySettingRepository.findSingleton()
                .orElseGet(this::createDefaultSetting);
        setting.setZelleQrImageUrl(qrImageUrl);
        PaymentGatewaySetting saved = paymentGatewaySettingRepository.save(setting);
        log.info("Zelle QR image URL updated successfully: {}", qrImageUrl);
        return mapToGatewayDto(saved);
    }

    private Optional<SubscriptionPlanCountry> resolvePlanCountryConfig(List<SubscriptionPlanCountry> configs, String country) {
        if (configs == null || configs.isEmpty()) {
            return Optional.empty();
        }
        Optional<SubscriptionPlanCountry> exact = configs.stream()
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()))
                .filter(c -> country.equalsIgnoreCase(c.getCountryCode()))
                .findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        return configs.stream()
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()))
                .filter(c -> IpGeolocationService.COUNTRY_ALL.equalsIgnoreCase(c.getCountryCode()))
                .findFirst();
    }

    private BigDecimal resolveFallbackClpRate() {
        BigDecimal rate = mercadoPagoProperties.getFallbackClpRate();
        return (rate != null && rate.compareTo(BigDecimal.ZERO) > 0) ? rate : BigDecimal.valueOf(950);
    }

    private PaymentGatewaySetting createDefaultSetting() {
        PaymentGatewaySetting defaultSetting = PaymentGatewaySetting.builder()
                .pagoMovilEnabled(true)
                .pagoMovilBank(defaultBankName)
                .pagoMovilPhone(defaultPhoneNumber)
                .pagoMovilIdNumber(defaultIdNumber)
                .pagoMovilAccountHolder(defaultAccountHolder)
                .pagoMovilCountries("VE")
                .binanceManualEnabled(true)
                .binancePayId(defaultBinancePayId)
                .binanceWalletAddress(defaultBinanceWalletAddress)
                .binanceNetwork(defaultBinanceNetwork)
                .binanceQrImageUrl(defaultBinanceQrImageUrl)
                .binanceCountries(IpGeolocationService.COUNTRY_ALL)
                .zelleEnabled(true)
                .zelleEmail(defaultZelleEmail)
                .zelleAccountHolder(defaultZelleAccountHolder)
                .zelleQrImageUrl(defaultZelleQrImageUrl != null && !defaultZelleQrImageUrl.isBlank() ? defaultZelleQrImageUrl : null)
                .zelleCountries("VE")
                .vexpayEnabled(true)
                .vexpayCountries("VE")
                .mercadoPagoEnabled(true)
                .mercadoPagoCountries("CL")
                .build();
        return paymentGatewaySettingRepository.save(defaultSetting);
    }

    private PaymentGatewaySettingsDto mapToGatewayDto(PaymentGatewaySetting s) {
        return PaymentGatewaySettingsDto.builder()
                .id(s.getId())
                .pagoMovilEnabled(s.getPagoMovilEnabled())
                .pagoMovilBank(s.getPagoMovilBank())
                .pagoMovilPhone(s.getPagoMovilPhone())
                .pagoMovilIdNumber(s.getPagoMovilIdNumber())
                .pagoMovilAccountHolder(s.getPagoMovilAccountHolder())
                .binanceManualEnabled(s.getBinanceManualEnabled())
                .binancePayId(s.getBinancePayId())
                .binanceWalletAddress(s.getBinanceWalletAddress())
                .binanceNetwork(s.getBinanceNetwork())
                .binanceQrImageUrl(s.getBinanceQrImageUrl())
                .zelleEnabled(s.getZelleEnabled() != null ? s.getZelleEnabled() : true)
                .zelleEmail(s.getZelleEmail() != null ? s.getZelleEmail() : defaultZelleEmail)
                .zelleAccountHolder(s.getZelleAccountHolder() != null ? s.getZelleAccountHolder() : defaultZelleAccountHolder)
                .zelleQrImageUrl(s.getZelleQrImageUrl())
                .vexpayEnabled(s.getVexpayEnabled() != null ? s.getVexpayEnabled() : true)
                .vexpayConfigured(vexPayProperties.isConfigured())
                .vexpayLivemode(vexPayProperties.isEffectiveLivemode())
                .mercadoPagoEnabled(s.getMercadoPagoEnabled() != null ? s.getMercadoPagoEnabled() : true)
                .mercadoPagoConfigured(mercadoPagoProperties.isConfigured())
                .mercadoPagoLivemode(mercadoPagoProperties.isEffectiveLivemode())
                .pagoMovilCountries(ipGeolocationService.parseCountryList(s.getPagoMovilCountries() != null ? s.getPagoMovilCountries() : "VE"))
                .vexpayCountries(ipGeolocationService.parseCountryList(s.getVexpayCountries() != null ? s.getVexpayCountries() : "VE"))
                .zelleCountries(ipGeolocationService.parseCountryList(s.getZelleCountries() != null ? s.getZelleCountries() : "VE"))
                .binanceCountries(ipGeolocationService.parseCountryList(s.getBinanceCountries() != null ? s.getBinanceCountries() : IpGeolocationService.COUNTRY_ALL))
                .mercadoPagoCountries(ipGeolocationService.parseCountryList(s.getMercadoPagoCountries() != null ? s.getMercadoPagoCountries() : "CL"))
                .updatedAt(s.getUpdatedAt())
                .build();
    }

    private SubscriptionPlanDto mapToDto(
            SubscriptionPlan plan,
            SubscriptionPlanCountry config,
            String detectedCountry,
            BigDecimal fallbackClpRate
    ) {
        String currency = config.getCurrencyCode() != null ? config.getCurrencyCode().toUpperCase(Locale.ROOT) : "USD";
        boolean isClp = "CLP".equals(currency) || "CL".equalsIgnoreCase(detectedCountry);

        Integer priceClp = null;
        boolean usingFallback = false;
        BigDecimal effectiveLocalPrice = config.getLocalPrice();

        if (isClp) {
            if (effectiveLocalPrice != null && effectiveLocalPrice.compareTo(BigDecimal.ZERO) > 0) {
                priceClp = effectiveLocalPrice.setScale(0, RoundingMode.HALF_UP).intValue();
            } else {
                priceClp = plan.getPriceUsd().multiply(fallbackClpRate).setScale(0, RoundingMode.HALF_UP).intValue();
                effectiveLocalPrice = BigDecimal.valueOf(priceClp);
                usingFallback = true;
            }
            currency = "CLP";
        } else if (effectiveLocalPrice == null) {
            effectiveLocalPrice = plan.getPriceUsd();
        }

        return SubscriptionPlanDto.builder()
                .id(plan.getId())
                .name(plan.getName())
                .priceUsd(plan.getPriceUsd())
                .durationDays(plan.getDurationDays())
                .maxVideos(plan.getMaxVideos())
                .hasRadarViews(plan.getHasRadarViews())
                .hasPdfCv(plan.getHasPdfCv())
                .countryCode(config.getCountryCode())
                .currencyCode(currency)
                .localPrice(effectiveLocalPrice)
                .priceClp(priceClp)
                .usingFallbackRate(usingFallback)
                .clpExchangeRate(isClp ? fallbackClpRate : null)
                .build();
    }
}
