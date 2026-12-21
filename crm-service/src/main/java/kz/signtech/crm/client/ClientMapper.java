package kz.signtech.crm.client;

import kz.signtech.crm.client.ClientDtos.ClientDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ClientMapper {

    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "branchName", source = "branch.name")
    ClientDto toDto(Client client);
}
