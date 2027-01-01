package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.core.auth.SsoAuthManager
import com.example.core.ui.AsyncHeroImage
import com.example.core.ui.ErrorBannerCard
import com.example.ui.theme.Cobalt400
import com.example.ui.theme.Cobalt600
import com.example.ui.theme.Navy950
import com.example.ui.theme.PureWhite
import com.example.ui.theme.Teal400

@Composable
fun AuthScreen(
  onAuthSuccess: () -> Unit,
  isCheckingSession: Boolean = false,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  var isLoading by remember { mutableStateOf(false) }
  var errorMessage by remember { mutableStateOf<String?>(null) }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Navy950),
  ) {
    AsyncHeroImage(
      drawableRes = R.drawable.img_auth_hero_1798764665787,
      contentDescription = stringResource(R.string.cd_auth_hero),
      modifier = Modifier
        .fillMaxWidth()
        .height(340.dp)
        .align(Alignment.TopCenter),
    )
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(360.dp)
        .align(Alignment.TopCenter)
        .background(
          Brush.verticalGradient(
            colors = listOf(
              Navy950.copy(alpha = 0.35f),
              Navy950.copy(alpha = 0.72f),
              Navy950,
            )
          )
        )
    )

    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 28.dp)
        .widthIn(max = 520.dp)
        .align(Alignment.Center),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Brand Mark
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          color = Cobalt600.copy(alpha = 0.2f),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, Cobalt400.copy(alpha = 0.4f)),
          modifier = Modifier.size(46.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              Icons.Rounded.VerifiedUser,
              contentDescription = null,
              tint = Teal400,
              modifier = Modifier.size(24.dp),
            )
          }
        }
        Column {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            color = PureWhite,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = stringResource(R.string.auth_brand_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = PureWhite.copy(alpha = 0.72f),
          )
        }
      }

      Spacer(Modifier.height(52.dp))

      // Headline & Security Pillars
      Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
          color = Teal400.copy(alpha = 0.14f),
          shape = RoundedCornerShape(999.dp),
          border = BorderStroke(1.dp, Teal400.copy(alpha = 0.35f)),
        ) {
          Text(
            text = "ZERO-TRUST ENTERPRISE ACCESS",
            style = MaterialTheme.typography.labelSmall,
            color = Teal400,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }

        Text(
          text = stringResource(R.string.auth_headline),
          style = MaterialTheme.typography.displaySmall,
          color = PureWhite,
        )

        Text(
          text = stringResource(R.string.auth_description),
          style = MaterialTheme.typography.bodyLarge,
          color = PureWhite.copy(alpha = 0.78f),
        )

        Spacer(Modifier.height(8.dp))

        AuthFeatureRow(
          icon = Icons.Rounded.Key,
          title = stringResource(R.string.auth_feature_sso_title),
          description = stringResource(R.string.auth_feature_sso_desc),
        )
        AuthFeatureRow(
          icon = Icons.Rounded.Lock,
          title = stringResource(R.string.auth_feature_vault_title),
          description = stringResource(R.string.auth_feature_vault_desc),
        )
        AuthFeatureRow(
          icon = Icons.Rounded.AdminPanelSettings,
          title = stringResource(R.string.auth_feature_rbac_title),
          description = stringResource(R.string.auth_feature_rbac_desc),
        )
      }

      Spacer(Modifier.height(36.dp))

      // Action Card
      Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (errorMessage != null) {
          ErrorBannerCard(message = errorMessage.orEmpty())
        }

        Button(
          onClick = {
            errorMessage = null
            isLoading = true
            SsoAuthManager.onGoogleSignInClicked(
              context = context,
              credentialManager = credentialManager,
              scope = scope,
              onAuthSuccess = {
                isLoading = false
                onAuthSuccess()
              },
              onAuthError = { msg ->
                isLoading = false
                errorMessage = msg
              },
              onAuthCancelled = {
                isLoading = false
                errorMessage = context.getString(R.string.auth_cancelled_notice)
              },
            )
          },
          enabled = !isLoading && !isCheckingSession,
          modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("google_sso_sign_in_button"),
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = Cobalt600,
            contentColor = PureWhite,
          ),
        ) {
          if (isLoading || isCheckingSession) {
            CircularProgressIndicator(
              modifier = Modifier.size(22.dp),
              color = PureWhite,
              strokeWidth = 2.dp,
            )
            Spacer(Modifier.size(10.dp))
            Text(
              text = if (isCheckingSession) {
                stringResource(R.string.auth_checking_session)
              } else {
                "Authenticating…"
              },
              style = MaterialTheme.typography.titleMedium,
            )
          } else {
            Text(
              text = stringResource(R.string.auth_sign_in_google),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }

        Text(
          text = "Protected by Android Keystore AES-256-GCM encryption and server-enforced Firestore security rules.",
          style = MaterialTheme.typography.bodySmall,
          color = PureWhite.copy(alpha = 0.56f),
        )
      }
    }
  }
}

@Composable
private fun AuthFeatureRow(
  icon: ImageVector,
  title: String,
  description: String,
) {
  Surface(
    color = Color.White.copy(alpha = 0.06f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier
          .size(38.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(Cobalt600.copy(alpha = 0.25f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = Cobalt400, modifier = Modifier.size(20.dp))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          color = PureWhite,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = description,
          style = MaterialTheme.typography.bodySmall,
          color = PureWhite.copy(alpha = 0.68f),
        )
      }
    }
  }
}
