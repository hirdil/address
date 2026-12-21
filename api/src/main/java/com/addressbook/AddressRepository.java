package com.addressbook;

import java.util.List;
import org.springframework.data.jpa.repository.*;

interface AddressRepository extends JpaRepository<AddressEntity,Long> {
    @Query("""
        select a from AddressEntity a
        where locate(lower(:q), lower(concat(a.name,' ',a.zip,' ',a.city,' ',a.street,' ',a.kind))) > 0
        order by a.id desc
        """)
    List<AddressEntity> search(String q);
}
