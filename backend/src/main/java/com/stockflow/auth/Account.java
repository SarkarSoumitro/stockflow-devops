package com.stockflow.auth;

import jakarta.persistence.*;
import lombok.Getter;

@Entity
@Table(name = "users")
@Getter
public class Account {
  @Id private Long id;
  private String name, email, passwordHash, role;
  private long revision;
  private boolean active;
}
