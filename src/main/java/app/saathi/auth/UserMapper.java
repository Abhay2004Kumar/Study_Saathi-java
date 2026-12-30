package app.saathi.auth;

import org.mapstruct.*;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
interface UserMapper {
  AuthDtos.SignedUser signed(UserAccount account, String token);
}
