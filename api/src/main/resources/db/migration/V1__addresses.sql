CREATE TABLE addresses (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name varchar(120) NOT NULL,
  zip varchar(4) NOT NULL CHECK (zip ~ '^[1-9][0-9]{3}$'),
  city varchar(100) NOT NULL,
  street varchar(180) NOT NULL,
  kind varchar(20) NOT NULL CHECK (kind IN ('Állandó','Ideiglenes'))
);
