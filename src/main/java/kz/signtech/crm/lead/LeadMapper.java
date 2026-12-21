package kz.signtech.crm.lead;

import kz.signtech.crm.lead.LeadDtos.LeadDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface LeadMapper {

    @Mapping(target = "managerId", source = "manager.id")
    @Mapping(target = "managerName", source = "manager.fullName")
    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "branchName", source = "branch.name")
    @Mapping(target = "clientId", source = "client.id")
    @Mapping(target = "orderId", source = "order.id")
    LeadDto toDto(Lead lead);
}
